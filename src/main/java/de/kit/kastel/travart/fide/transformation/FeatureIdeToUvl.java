package de.kit.kastel.travart.fide.transformation;

import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.helpers.UVLTexts;
import de.ovgu.featureide.fm.core.base.IConstraint;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import de.vill.model.Feature;
import de.vill.model.Group;
import de.vill.model.Group.GroupType;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.EquivalenceConstraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.prop4j.And;
import org.prop4j.AtMost;
import org.prop4j.Equals;
import org.prop4j.Implies;
import org.prop4j.Literal;
import org.prop4j.Node;
import org.prop4j.Not;
import org.prop4j.Or;

/**
 * Transforms a FeatureIDE model to UVL. The rules are described in
 * <code>docs/FeatureIDEToUVL.md</code>.
 */
final class FeatureIdeToUvl {

    private static final Logger LOGGER = LogManager.getLogger();

    /** UVL does not allow these characters in names, not even with quotes. */
    private static final String INVALID_CHARACTERS = "[\".\\r\\n]";

    private final de.vill.model.FeatureModel result = new de.vill.model.FeatureModel();
    /** The new features for the names in FeatureIDE. */
    private final Map<String, Feature> features = new LinkedHashMap<>();

    private final Set<String> names = new HashSet<>();

    private final boolean isRoundTrip;
    /** Only needed for ROUNDTRIP: all constraints as text, and those that a group replaces. */
    private final Set<String> constraintKeys = new HashSet<>();

    private final Set<String> replaced = new HashSet<>();
    private final Set<String> usedInConstraints = new HashSet<>();
    /** The features in the metadata for their texts. */
    private Map<String, Feature> originals = Map.of();

    private FeatureIdeToUvl(boolean isRoundTrip) {
        this.isRoundTrip = isRoundTrip;
    }

    /** @param isRoundTrip whether the metadata of a model that was written in UVL is used */
    static de.vill.model.FeatureModel transform(final FeatureModel model, final boolean isRoundTrip)
            throws NotSupportedVariabilityTypeException {
        return new FeatureIdeToUvl(isRoundTrip).run(model);
    }

    private de.vill.model.FeatureModel run(FeatureModel model) throws NotSupportedVariabilityTypeException {
        IFeatureStructure root = model.getStructure().getRoot();
        if (root == null) {
            throw new NotSupportedVariabilityTypeException("The FeatureIDE model has no root feature");
        }
        // Names that are valid never change
        model.getFeatures().stream()
                .map(f -> f.getName())
                .filter(n -> n.equals(withoutInvalidCharacters(n)))
                .forEach(names::add);
        if (isRoundTrip) {
            readMetadata(model);
        }
        result.setRootFeature(createFeature(root));
        int descriptions = 0;
        for (IConstraint constraint : model.getConstraints()) {
            if (!replaced.isEmpty() && replaced.contains(CardinalityConstraints.toKey(constraint.getNode()))) {
                continue;
            }
            result.getOwnConstraints().add(toConstraint(constraint.getNode()));
            descriptions += constraint.getDescription() == null
                            || constraint.getDescription().isBlank()
                    ? 0
                    : 1;
        }
        if (descriptions > 0) {
            LOGGER.warn("UVL has no descriptions for constraints, {} of them are lost", descriptions);
        }
        return isRoundTrip
                ? UVLTexts.addConstraints(result, FeatureIdeMetadata.getConstraints(root.getFeature()))
                : result;
    }

    private void readMetadata(FeatureModel model) {
        originals = UVLTexts.readFeatures(model.getFeatures().stream()
                .map(FeatureIdeMetadata::getFeature)
                .flatMap(Optional::stream)
                .toList());
        if (model.getFeatures().stream()
                .anyMatch(f -> FeatureIdeMetadata.isHelper(f)
                        || FeatureIdeMetadata.getGroup(f).isPresent())) {
            for (IConstraint constraint : model.getConstraints()) {
                constraintKeys.add(CardinalityConstraints.toKey(constraint.getNode()));
                usedInConstraints.addAll(constraint.getNode().getContainedFeatures());
            }
        }
    }

    private Feature createFeature(IFeatureStructure structure) {
        String name = structure.getFeature().getName();
        Feature feature = new Feature(createName(name));
        features.put(name, feature);
        result.getFeatureMap().put(feature.getFeatureName(), feature);
        if (structure.isAbstract()) {
            TraVarTUtils.setAbstract(feature, true);
        }
        if (structure.isHidden()) {
            TraVarTUtils.setHidden(feature, true);
        }
        FeatureIdeDescriptions.addToFeature(structure.getFeature(), feature);
        FeatureIdeMetadata.getFeature(structure.getFeature())
                .map(originals::get)
                .ifPresent(o -> FeatureIdeMetadata.restore(feature, o));
        if (structure.isAlternative()) {
            addGroup(feature, new Group(GroupType.ALTERNATIVE), structure.getChildren());
        } else if (structure.isOr()) {
            addGroup(feature, new Group(GroupType.OR), structure.getChildren());
        } else {
            addGroups(feature, structure);
        }
        return feature;
    }

    /**
     * The first feature of each group decides about the order. An or or alternative
     * group with one feature is here too, FeatureIDE treats it as mandatory.
     */
    private void addGroups(Feature feature, IFeatureStructure structure) {
        Set<String> cardinalities = isRoundTrip ? findCardinalities(structure) : Set.of();
        Map<String, Group> groups = new LinkedHashMap<>();
        Map<Group, List<IFeatureStructure>> members = new IdentityHashMap<>();
        for (IFeatureStructure child : structure.getChildren()) {
            Optional<String> cardinality =
                    FeatureIdeMetadata.getGroup(child.getFeature()).filter(cardinalities::contains);
            if (isRoundTrip && isHelper(child)) {
                Group group = new Group(child.isOr() ? GroupType.OR : GroupType.ALTERNATIVE);
                groups.put("helper " + child.getFeature().getName(), group);
                members.put(group, child.getChildren());
                continue;
            }
            GroupType type = cardinality.isPresent()
                    ? GroupType.GROUP_CARDINALITY
                    : child.isMandatory() ? GroupType.MANDATORY : GroupType.OPTIONAL;
            Group group = groups.computeIfAbsent(cardinality.orElse(type.toString()), k -> new Group(type));
            cardinality.flatMap(FeatureIdeMetadata::toCardinality).ifPresent(group::setCardinality);
            members.computeIfAbsent(group, g -> new ArrayList<>()).add(child);
        }
        for (Group group : groups.values()) {
            addGroup(feature, group, members.get(group));
        }
    }

    /** Without the helper, its group belongs to the feature above it. */
    private boolean isHelper(IFeatureStructure structure) {
        if (!FeatureIdeMetadata.isHelper(structure.getFeature())) {
            return false;
        }
        String name = structure.getFeature().getName();
        boolean isOnlyHelper = (structure.isOr() || structure.isAlternative())
                && structure.isMandatory()
                && structure.isAbstract()
                && !structure.isHidden()
                && !usedInConstraints.contains(name);
        if (!isOnlyHelper) {
            LOGGER.warn("The feature {} was changed, so it is not treated as a helper anymore", name);
        }
        return isOnlyHelper;
    }

    /**
     * Finds the groups with a cardinality whose constraints are still the same. The
     * group replaces these constraints, so the configurations do not change.
     */
    private Set<String> findCardinalities(IFeatureStructure parent) {
        Map<String, List<IFeatureStructure>> groups = new LinkedHashMap<>();
        parent.getChildren()
                .forEach(c -> FeatureIdeMetadata.getGroup(c.getFeature())
                        .ifPresent(g -> groups.computeIfAbsent(g, k -> new ArrayList<>())
                                .add(c)));
        groups.entrySet().removeIf(group -> {
            Optional<List<String>> keys = FeatureIdeMetadata.toCardinality(group.getKey())
                    .filter(c -> group.getValue().stream().noneMatch(IFeatureStructure::isMandatory))
                    .map(c -> CardinalityConstraints.of(
                            parent.getFeature().getName(),
                            group.getValue().stream()
                                    .map(m -> m.getFeature().getName())
                                    .toList(),
                            c))
                    .map(nodes ->
                            nodes.stream().map(CardinalityConstraints::toKey).toList())
                    .filter(constraintKeys::containsAll);
            if (keys.isEmpty()) {
                LOGGER.warn(
                        "The metadata {} below {} is ignored, because the group or its constraints were changed",
                        group.getKey(),
                        parent.getFeature().getName());
            }
            keys.ifPresent(replaced::addAll);
            return keys.isEmpty();
        });
        return groups.keySet();
    }

    private void addGroup(Feature parent, Group group, List<IFeatureStructure> members) {
        group.setParentFeature(parent);
        for (IFeatureStructure member : members) {
            Feature feature = createFeature(member);
            feature.setParentGroup(group);
            group.getFeatures().add(feature);
        }
        parent.addChildren(group);
    }

    private String createName(String original) {
        String name = withoutInvalidCharacters(original);
        if (name.equals(original)) {
            return name;
        }
        String unique = name;
        for (int i = 2; !names.add(unique); i++) {
            unique = name + "_" + i;
        }
        LOGGER.warn("The name {} is not possible in UVL, the feature is called {}", original, unique);
        return unique;
    }

    private static String withoutInvalidCharacters(String name) {
        return name.replaceAll(INVALID_CHARACTERS, "_");
    }

    private Constraint toConstraint(Node node) throws NotSupportedVariabilityTypeException {
        return switch (node) {
            case Literal literal -> {
                Feature feature = features.get(String.valueOf(literal.var));
                if (feature == null) {
                    throw new NotSupportedVariabilityTypeException(
                            "There is no feature " + literal.var + ", but a constraint uses it");
                }
                LiteralConstraint constraint = new LiteralConstraint(feature);
                yield literal.positive ? constraint : new NotConstraint(constraint);
            }
            case Not not -> new NotConstraint(toConstraint(not.getChildren()[0]));
            case Implies implies ->
                new ImplicationConstraint(
                        toConstraint(implies.getChildren()[0]), toConstraint(implies.getChildren()[1]));
            case Equals equals ->
                new EquivalenceConstraint(toConstraint(equals.getChildren()[0]), toConstraint(equals.getChildren()[1]));
            case And and -> and(toConstraints(and));
            case Or or -> or(toConstraints(or));
            case AtMost atMost when atMost.max == 1 -> atMostOne(atMost);
            default -> throw new NotSupportedVariabilityTypeException("The constraint " + node + " is not supported");
        };
    }

    private List<Constraint> toConstraints(Node node) throws NotSupportedVariabilityTypeException {
        if (node.getChildren().length == 0) {
            throw new NotSupportedVariabilityTypeException(
                    "A constraint contains an \"and\" or \"or\" without any parts");
        }
        List<Constraint> parts = new ArrayList<>();
        for (Node child : node.getChildren()) {
            parts.add(toConstraint(child));
        }
        return parts;
    }

    /** No two of the parts are true at the same time. */
    private Constraint atMostOne(AtMost node) throws NotSupportedVariabilityTypeException {
        List<Constraint> pairs = new ArrayList<>();
        for (int i = 0; i < node.getChildren().length; i++) {
            for (int j = i + 1; j < node.getChildren().length; j++) {
                pairs.add(new NotConstraint(
                        new AndConstraint(toConstraint(node.getChildren()[i]), toConstraint(node.getChildren()[j]))));
            }
        }
        if (pairs.isEmpty()) {
            throw new NotSupportedVariabilityTypeException("The constraint " + node + " needs at least two parts");
        }
        return and(pairs);
    }

    private static Constraint and(List<Constraint> parts) {
        return parts.size() == 1 ? parts.getFirst() : new AndConstraint(parts.toArray(Constraint[]::new));
    }

    private static Constraint or(List<Constraint> parts) {
        return parts.size() == 1 ? parts.getFirst() : new OrConstraint(parts.toArray(Constraint[]::new));
    }
}
