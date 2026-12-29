package de.kit.kastel.travart.fide.transformation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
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

import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import de.kit.kastel.travart.fide.factory.impl.FeatureIdeFactory;
import de.ovgu.featureide.fm.core.base.IFeature;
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
import de.vill.model.constraint.ParenthesisConstraint;

/**
 * Transforms a UVL model to FeatureIDE. The rules are described in
 * <code>docs/UVLToFeatureIDE.md</code>.
 */
final class UvlToFeatureIde {

	private static final Logger LOGGER = LogManager.getLogger();

	/** The bound of a large group can need very many constraints. */
	private static final int MAX_CONSTRAINTS = 4000;

	private final FeatureModel result = FeatureIdeFactory.getInstance().create();
	private final Set<String> names = new HashSet<>();
	private final List<Node> cardinalities = new ArrayList<>();

	private UvlToFeatureIde() {
	}

	static FeatureModel transform(final de.vill.model.FeatureModel model) throws NotSupportedVariabilityTypeException {
		return new UvlToFeatureIde().run(model);
	}

	private FeatureModel run(de.vill.model.FeatureModel model) throws NotSupportedVariabilityTypeException {
		names.addAll(TraVarTUtils.getFeatureMapFromRoot(model.getRootFeature()).keySet());
		result.getStructure().setRoot(createFeature(model.getRootFeature()));
		result.getStructure().getRoot().setMandatory(true);
		cardinalities.forEach(this::addConstraint);
		for (Constraint constraint : model.getConstraints()) {
			toNode(constraint).ifPresentOrElse(this::addConstraint, () -> LOGGER.warn(
					"FeatureIDE cannot express {}, the constraint is left out and some wrong configurations are possible", constraint));
		}
		return result;
	}

	private void addConstraint(Node node) {
		result.addConstraint(new de.ovgu.featureide.fm.core.base.impl.Constraint(result, node));
	}

	private IFeatureStructure createFeature(Feature feature) throws NotSupportedVariabilityTypeException {
		IFeatureStructure structure = add(feature.getFeatureName());
		structure.setAbstract(TraVarTUtils.isAbstract(feature));
		structure.setHidden(TraVarTUtils.isHidden(feature));
		FeatureIdeDescriptions.addToFeatureIde(feature, structure.getFeature());
		List<Group> groups = feature.getChildren().stream().filter(g -> !g.getFeatures().isEmpty()).toList();
		if (groups.size() == 1) {
			addGroup(structure, groups.getFirst());
			return structure;
		}
		structure.setAnd();
		for (Group group : groups) {
			GroupType type = typeOf(group);
			if (type == GroupType.OR || type == GroupType.ALTERNATIVE) {
				// FeatureIDE has only one group below a feature
				IFeatureStructure helper = add(createHelperName(feature, type));
				helper.setAbstract(true);
				helper.setMandatory(true);
				structure.addChild(helper);
				addGroup(helper, group);
			} else {
				addGroup(structure, group);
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
		int upper = group.GROUPTYPE == GroupType.GROUP_CARDINALITY ? Math.min(group.getCardinality().upper, size) : size;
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
			yield lower == 1 && upper == 1 ? GroupType.ALTERNATIVE : lower == 1 && upper == size ? GroupType.OR : group.GROUPTYPE;
		}
		};
	}

	private void addGroup(IFeatureStructure parent, Group group) throws NotSupportedVariabilityTypeException {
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
		}
		if (type == GroupType.GROUP_CARDINALITY) {
			addCardinality(parent.getFeature().getName(), group);
		}
	}

	/** The features of the group are optional, and constraints ensure the bounds. */
	private void addCardinality(String parent, Group group) {
		List<String> members = group.getFeatures().stream().map(Feature::getFeatureName).toList();
		int size = members.size();
		int lower = group.getCardinality().lower;
		int upper = group.getCardinality().upper;
		if (lower > size || lower > upper) {
			// The group can never be valid, so the feature above it cannot be selected
			cardinalities.add(new Not(new Literal(parent)));
			return;
		}
		// At least 2 of 3: one of every two features
		if (lower > 0 && isPossible(group, parent, size - lower + 1)) {
			for (List<String> part : subsets(members, size - lower + 1)) {
				cardinalities.add(new Implies(new Literal(parent),
						part.size() == 1 ? new Literal(part.getFirst()) : new Or(toLiterals(part))));
			}
		}
		if (upper == 1) {
			cardinalities.add(new AtMost(1, toLiterals(members)));
		} else if (upper < size && isPossible(group, parent, upper + 1)) {
			// At most 2 of 4: never three features together
			for (List<String> part : subsets(members, upper + 1)) {
				cardinalities.add(new Not(part.size() == 1 ? new Literal(part.getFirst()) : new And(toLiterals(part))));
			}
		}
	}

	private static Node[] toLiterals(List<String> features) {
		return features.stream().map(Literal::new).toArray(Node[]::new);
	}

	private static boolean isPossible(Group group, String parent, int selected) {
		if (combinations(group.getFeatures().size(), selected) <= MAX_CONSTRAINTS) {
			return true;
		}
		LOGGER.warn("The cardinality {} of a group below {} needs too many constraints, some wrong configurations are possible",
				group.getCardinality(), parent);
		return false;
	}

	/** How many subsets there are, but never more than needed for the limit. */
	private static long combinations(int size, int selected) {
		long number = 1;
		for (int i = 1; i <= Math.min(selected, size - selected) && number <= MAX_CONSTRAINTS; i++) {
			number = number * (size - i + 1) / i;
		}
		return number;
	}

	private static List<List<String>> subsets(List<String> elements, int size) {
		if (size == 0) {
			return List.of(List.of());
		}
		List<List<String>> subsets = new ArrayList<>();
		for (int i = 0; i <= elements.size() - size; i++) {
			for (List<String> rest : subsets(elements.subList(i + 1, elements.size()), size - 1)) {
				List<String> subset = new ArrayList<>(List.of(elements.get(i)));
				subset.addAll(rest);
				subsets.add(subset);
			}
		}
		return subsets;
	}

	/** Returns nothing if FeatureIDE cannot express a part of the constraint, for example numbers. */
	private static Optional<Node> toNode(Constraint constraint) {
		return switch (constraint) {
		case LiteralConstraint c when c.getReference() instanceof Feature f -> Optional.of(new Literal(f.getFeatureName()));
		case ParenthesisConstraint c -> toNode(c.getContent());
		case NotConstraint c -> toNode(c.getContent()).map(Not::new);
		case ImplicationConstraint c -> toNodes(List.of(c.getLeft(), c.getRight())).map(p -> new Implies(p[0], p[1]));
		case EquivalenceConstraint c -> toNodes(List.of(c.getLeft(), c.getRight())).map(p -> new Equals(p[0], p[1]));
		case AndConstraint c -> toNodes(c.getChildren()).map(p -> p.length == 1 ? p[0] : new And(p));
		case OrConstraint c -> toNodes(c.getChildren()).map(p -> p.length == 1 ? p[0] : new Or(p));
		default -> Optional.empty();
		};
	}

	private static Optional<Node[]> toNodes(Collection<Constraint> constraints) {
		List<Node> nodes = constraints.stream().map(UvlToFeatureIde::toNode).flatMap(Optional::stream).toList();
		return nodes.size() == constraints.size() ? Optional.of(nodes.toArray(Node[]::new)) : Optional.empty();
	}
}
