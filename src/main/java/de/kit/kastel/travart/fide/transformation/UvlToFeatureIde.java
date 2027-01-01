package de.kit.kastel.travart.fide.transformation;

import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.helpers.NamedReference;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.helpers.UVLTexts;
import de.kit.kastel.travart.fide.factory.impl.FeatureIdeFactory;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import de.vill.model.Feature;
import de.vill.model.FeatureType;
import de.vill.model.Group;
import de.vill.model.Group.GroupType;
import de.vill.model.constraint.AndConstraint;
import de.vill.model.constraint.Constraint;
import de.vill.model.constraint.EquivalenceConstraint;
import de.vill.model.constraint.ImplicationConstraint;
import de.vill.model.constraint.LiteralConstraint;
import de.vill.model.constraint.NotConstraint;
import de.vill.model.constraint.OrConstraint;
import de.vill.model.constraint.ParenthesisConstraint;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.prop4j.And;
import org.prop4j.Equals;
import org.prop4j.Implies;
import org.prop4j.Literal;
import org.prop4j.Node;
import org.prop4j.Not;
import org.prop4j.Or;

/**
 * Transforms a UVL model to FeatureIDE. The rules are described in
 * <code>docs/UVLToFeatureIDE.md</code>.
 */
final class UvlToFeatureIde {

    private static final Logger LOGGER = LogManager.getLogger();

    private final FeatureModel result = FeatureIdeFactory.getInstance().create();
    private final Set<String> names = new HashSet<>();
    private final List<Node> cardinalities = new ArrayList<>();

    private final boolean isRoundTrip;
    /** Only needed for the warnings of ONEWAY. */
    private final Set<String> lostAttributes = new TreeSet<>();

    private int lostTypes = 0;
    private int lostCardinalities = 0;

    private UvlToFeatureIde(boolean isRoundTrip) {
        this.isRoundTrip = isRoundTrip;
    }

    /** @param isRoundTrip whether the result contains the metadata that the way back needs */
    static FeatureModel transform(final de.vill.model.FeatureModel model, final boolean isRoundTrip)
            throws NotSupportedVariabilityTypeException {
        return new UvlToFeatureIde(isRoundTrip).run(model);
    }

    private FeatureModel run(de.vill.model.FeatureModel model) throws NotSupportedVariabilityTypeException {
        names.addAll(TraVarTUtils.getFeatureMapFromRoot(model.getRootFeature()).keySet());
        result.getStructure().setRoot(createFeature(model.getRootFeature()));
        result.getStructure().getRoot().setMandatory(true);
        cardinalities.forEach(this::addConstraint);
        List<String> notExpressed = new ArrayList<>();
        for (Constraint constraint : model.getConstraints()) {
            toNode(constraint)
                    .ifPresentOrElse(this::addConstraint, () -> notExpressed.add(UVLTexts.writeConstraint(constraint)));
        }
        notExpressed.forEach(c -> LOGGER.warn(
                "FeatureIDE cannot express {}, the constraint is left out and some wrong configurations are possible",
                c));
        if (isRoundTrip) {
            FeatureIdeMetadata.addConstraints(result.getStructure().getRoot().getFeature(), notExpressed);
        }
        warnAboutLostElements();
        return result;
    }

    private void warnAboutLostElements() {
        if (!lostAttributes.isEmpty()) {
            LOGGER.warn("FeatureIDE cannot store the attributes {}, they are lost", lostAttributes);
        }
        if (lostTypes > 0) {
            LOGGER.warn("FeatureIDE has only Boolean features, the types of {} features are lost", lostTypes);
        }
        if (lostCardinalities > 0) {
            LOGGER.warn("FeatureIDE has no cardinalities of features, {} of them are lost", lostCardinalities);
        }
    }

    private void storeOther(Feature feature, IFeature target) {
        if (!FeatureIdeMetadata.isNeeded(feature)) {
            return;
        }
        if (isRoundTrip) {
            FeatureIdeMetadata.addFeature(target, feature);
            return;
        }
        lostAttributes.addAll(FeatureIdeMetadata.lostAttributes(feature));
        lostTypes += feature.getFeatureType() == null || feature.getFeatureType() == FeatureType.BOOL ? 0 : 1;
        lostCardinalities += FeatureIdeMetadata.hasStandardCardinality(feature) ? 0 : 1;
    }

    private void addConstraint(Node node) {
        result.addConstraint(new de.ovgu.featureide.fm.core.base.impl.Constraint(result, node));
    }

    private IFeatureStructure createFeature(Feature feature) throws NotSupportedVariabilityTypeException {
        IFeatureStructure structure = add(feature.getFeatureName());
        structure.setAbstract(TraVarTUtils.isAbstract(feature));
        structure.setHidden(TraVarTUtils.isHidden(feature));
        FeatureIdeDescriptions.addToFeatureIde(feature, structure.getFeature());
        storeOther(feature, structure.getFeature());
        List<Group> groups = feature.getChildren().stream()
                .filter(g -> !g.getFeatures().isEmpty())
                .toList();
        if (groups.size() == 1) {
            addGroup(structure, groups.getFirst(), 1);
            return structure;
        }
        structure.setAnd();
        Map<String, Integer> numbers = new HashMap<>();
        for (Group group : groups) {
            GroupType type = typeOf(group);
            if (type == GroupType.OR || type == GroupType.ALTERNATIVE) {
                // FeatureIDE has only one group below a feature
                IFeatureStructure helper = add(createHelperName(feature, type));
                helper.setAbstract(true);
                helper.setMandatory(true);
                if (isRoundTrip) {
                    FeatureIdeMetadata.setHelper(helper.getFeature());
                }
                structure.addChild(helper);
                addGroup(helper, group, 1);
            } else {
                addGroup(
                        structure,
                        group,
                        type == GroupType.GROUP_CARDINALITY
                                ? numbers.merge(group.getCardinality().toString(), 1, Integer::sum)
                                : 1);
            }
        }
        return structure;
    }

    private IFeatureStructure add(String name) throws NotSupportedVariabilityTypeException {
        IFeature feature = new de.ovgu.featureide.fm.core.base.impl.Feature(result, name);
        if (!result.addFeature(feature)) {
            throw new NotSupportedVariabilityTypeException("There are two features with the name " + name);
        }
        return feature.getStructure();
    }

    /** The same names as in the UVL reader of FeatureIDE 3.12.0. */
    private String createHelperName(Feature parent, GroupType type) {
        int index = 0;
        while (!names.add(parent.getFeatureName() + "_" + type + "_" + index)) {
            index++;
        }
        return parent.getFeatureName() + "_" + type + "_" + index;
    }

    /** Cardinalities that have the same meaning as another group are treated like it. */
    private static GroupType typeOf(Group group) {
        int size = group.getFeatures().size();
        int lower = group.GROUPTYPE == GroupType.GROUP_CARDINALITY ? group.getCardinality().lower : 1;
        int upper =
                group.GROUPTYPE == GroupType.GROUP_CARDINALITY ? Math.min(group.getCardinality().upper, size) : size;
        return switch (group.GROUPTYPE) {
            case OPTIONAL, MANDATORY -> group.GROUPTYPE;
            // Such a group needs its only feature
            case OR, ALTERNATIVE -> size == 1 ? GroupType.MANDATORY : group.GROUPTYPE;
            case GROUP_CARDINALITY -> {
                if (lower > upper) {
                    yield group.GROUPTYPE;
                }
                if (lower == 0 && upper == size) {
                    yield GroupType.OPTIONAL;
                }
                if (lower == size) {
                    yield GroupType.MANDATORY;
                }
                yield lower == 1 && upper == 1
                        ? GroupType.ALTERNATIVE
                        : lower == 1 && upper == size ? GroupType.OR : group.GROUPTYPE;
            }
        };
    }

    /** @param number the position, if the feature has several groups with this cardinality */
    private void addGroup(IFeatureStructure parent, Group group, int number)
            throws NotSupportedVariabilityTypeException {
        GroupType type = typeOf(group);
        switch (type) {
            case OR -> parent.setOr();
            case ALTERNATIVE -> parent.setAlternative();
            default -> parent.setAnd();
        }
        for (Feature member : group.getFeatures()) {
            IFeatureStructure child = createFeature(member);
            child.setMandatory(type == GroupType.MANDATORY);
            parent.addChild(child);
            if (type == GroupType.GROUP_CARDINALITY && isRoundTrip) {
                FeatureIdeMetadata.addGroup(child.getFeature(), group.getCardinality(), number);
            }
        }
        if (type == GroupType.GROUP_CARDINALITY) {
            // The features of the group are optional, and constraints ensure the bounds
            cardinalities.addAll(CardinalityConstraints.of(
                    parent.getFeature().getName(),
                    group.getFeatures().stream().map(Feature::getFeatureName).toList(),
                    group.getCardinality()));
        }
    }

    /** Returns nothing if FeatureIDE cannot express a part of the constraint, for example numbers. */
    private Optional<Node> toNode(Constraint constraint) {
        return switch (constraint) {
            case LiteralConstraint c
            when c.getReference() instanceof Feature f -> Optional.of(new Literal(f.getFeatureName()));
            // Constraints that were created by a transformation refer to a feature by its name only
            case LiteralConstraint c
            when c.getReference() instanceof NamedReference(String name) && names.contains(name) ->
                Optional.of(new Literal(name));
            case ParenthesisConstraint c -> toNode(c.getContent());
            case NotConstraint c -> toNode(c.getContent()).map(Not::new);
            case ImplicationConstraint c ->
                toNodes(List.of(c.getLeft(), c.getRight())).map(p -> new Implies(p[0], p[1]));
            case EquivalenceConstraint c ->
                toNodes(List.of(c.getLeft(), c.getRight())).map(p -> new Equals(p[0], p[1]));
            case AndConstraint c -> toNodes(c.getChildren()).map(p -> p.length == 1 ? p[0] : new And(p));
            case OrConstraint c -> toNodes(c.getChildren()).map(p -> p.length == 1 ? p[0] : new Or(p));
            default -> Optional.empty();
        };
    }

    private Optional<Node[]> toNodes(Collection<Constraint> constraints) {
        List<Node> nodes =
                constraints.stream().map(this::toNode).flatMap(Optional::stream).toList();
        return nodes.size() == constraints.size() ? Optional.of(nodes.toArray(Node[]::new)) : Optional.empty();
    }
}
