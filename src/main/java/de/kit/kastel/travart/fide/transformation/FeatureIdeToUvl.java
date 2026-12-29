package de.kit.kastel.travart.fide.transformation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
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

	private FeatureIdeToUvl() {
	}

	static de.vill.model.FeatureModel transform(final FeatureModel model) throws NotSupportedVariabilityTypeException {
		return new FeatureIdeToUvl().run(model);
	}

	private de.vill.model.FeatureModel run(FeatureModel model) throws NotSupportedVariabilityTypeException {
		IFeatureStructure root = model.getStructure().getRoot();
		if (root == null) {
			throw new NotSupportedVariabilityTypeException("The FeatureIDE model has no root feature");
		}
		// Names that are valid never change
		model.getFeatures().stream().map(f -> f.getName()).filter(n -> n.equals(withoutInvalidCharacters(n))).forEach(names::add);
		result.setRootFeature(createFeature(root));
		int descriptions = 0;
		for (IConstraint constraint : model.getConstraints()) {
			result.getOwnConstraints().add(toConstraint(constraint.getNode()));
			descriptions += constraint.getDescription() == null || constraint.getDescription().isBlank() ? 0 : 1;
		}
		if (descriptions > 0) {
			LOGGER.warn("UVL has no descriptions for constraints, {} of them are lost", descriptions);
		}
		return result;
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
		if (structure.isAlternative()) {
			addGroup(feature, GroupType.ALTERNATIVE, structure.getChildren());
		} else if (structure.isOr()) {
			addGroup(feature, GroupType.OR, structure.getChildren());
		} else {
			// Also for an or or alternative group with one feature, FeatureIDE treats it as mandatory
			addGroup(feature, GroupType.MANDATORY, structure.getChildren().stream().filter(IFeatureStructure::isMandatory).toList());
			addGroup(feature, GroupType.OPTIONAL, structure.getChildren().stream().filter(c -> !c.isMandatory()).toList());
		}
		return feature;
	}

	private void addGroup(Feature parent, GroupType type, List<IFeatureStructure> members) {
		if (members.isEmpty()) {
			return;
		}
		Group group = new Group(type);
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
				throw new NotSupportedVariabilityTypeException("There is no feature " + literal.var + ", but a constraint uses it");
			}
			LiteralConstraint constraint = new LiteralConstraint(feature);
			yield literal.positive ? constraint : new NotConstraint(constraint);
		}
		case Not not -> new NotConstraint(toConstraint(not.getChildren()[0]));
		case Implies implies -> new ImplicationConstraint(toConstraint(implies.getChildren()[0]), toConstraint(implies.getChildren()[1]));
		case Equals equals -> new EquivalenceConstraint(toConstraint(equals.getChildren()[0]), toConstraint(equals.getChildren()[1]));
		case And and -> and(toConstraints(and));
		case Or or -> or(toConstraints(or));
		case AtMost atMost when atMost.max == 1 -> atMostOne(atMost);
		default -> throw new NotSupportedVariabilityTypeException("The constraint " + node + " is not supported");
		};
	}

	private List<Constraint> toConstraints(Node node) throws NotSupportedVariabilityTypeException {
		if (node.getChildren().length == 0) {
			throw new NotSupportedVariabilityTypeException("A constraint contains an \"and\" or \"or\" without any parts");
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
