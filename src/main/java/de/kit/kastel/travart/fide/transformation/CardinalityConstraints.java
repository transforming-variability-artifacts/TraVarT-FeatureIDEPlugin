package de.kit.kastel.travart.fide.transformation;

import de.vill.model.Cardinality;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.prop4j.And;
import org.prop4j.AtMost;
import org.prop4j.Implies;
import org.prop4j.Literal;
import org.prop4j.Node;
import org.prop4j.Not;
import org.prop4j.Or;

/** The constraints for a group with a cardinality that FeatureIDE does not have, for example <code>[1..2]</code>. */
final class CardinalityConstraints {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The bound of a large group can need very many constraints. */
    private static final int MAX_CONSTRAINTS = 4000;

    private CardinalityConstraints() {}

    /**
     * @param parent  the feature above the group
     * @param members the features of the group
     */
    static List<Node> of(final String parent, final List<String> members, final Cardinality cardinality) {
        int size = members.size();
        int lower = cardinality.lower;
        int upper = cardinality.upper;
        if (lower > size || lower > upper) {
            // The group can never be valid, so the feature above it cannot be selected
            return List.of(new Not(new Literal(parent)));
        }
        List<Node> result = new ArrayList<>();
        // At least 2 of 3: one of every two features
        if (lower > 0 && isPossible(parent, cardinality, size, size - lower + 1)) {
            for (List<String> part : subsets(members, size - lower + 1)) {
                result.add(new Implies(
                        new Literal(parent),
                        part.size() == 1 ? new Literal(part.getFirst()) : new Or(toLiterals(part))));
            }
        }
        if (upper == 1) {
            result.add(new AtMost(1, toLiterals(members)));
        } else if (upper < size && isPossible(parent, cardinality, size, upper + 1)) {
            // At most 2 of 4: never three features together
            for (List<String> part : subsets(members, upper + 1)) {
                result.add(new Not(part.size() == 1 ? new Literal(part.getFirst()) : new And(toLiterals(part))));
            }
        }
        return result;
    }

    /** A text that is the same for two constraints that only have another order of their parts. */
    static String toKey(final Node node) {
        if (node instanceof Literal literal) {
            return literal.positive ? "(" + literal.var + ")" : "Not" + "[(" + literal.var + ")]";
        }
        Stream<String> parts = Stream.of(node.getChildren()).map(CardinalityConstraints::toKey);
        return node.getClass().getSimpleName() + (node instanceof Implies ? parts : parts.sorted()).toList();
    }

    private static Node[] toLiterals(List<String> features) {
        return features.stream().map(Literal::new).toArray(Node[]::new);
    }

    private static boolean isPossible(String parent, Cardinality cardinality, int size, int selected) {
        if (combinations(size, selected) <= MAX_CONSTRAINTS) {
            return true;
        }
        LOGGER.warn(
                "The cardinality {} of a group below {} needs too many constraints, some wrong configurations are possible",
                cardinality,
                parent);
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
            String first = elements.get(i);
            subsets.addAll(subsets(elements.subList(i + 1, elements.size()), size - 1).stream()
                    .map(rest -> Stream.concat(Stream.of(first), rest.stream()).collect(Collectors.toList()))
                    .toList());
        }
        return subsets;
    }
}
