package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.kit.kastel.travart.fide.io.FeatureIdeSerializer;
import de.kit.kastel.travart.fide.transformation.FeatureIdeModelTransformer;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import de.vill.model.constraint.ImplicationConstraint;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The rules in <code>docs/UVLToFeatureIDE.md</code>. */
class UvlToFeatureIdeTest {

    private static final FeatureIdeModelTransformer TRANSFORMER = new FeatureIdeModelTransformer();

    private static de.vill.model.FeatureModel read(String uvl) throws Exception {
        return new UVLDeserializer().deserialize(uvl, UVLSerializer.UVL_FORMAT);
    }

    /** Writes the FeatureIDE file and reads it again. */
    private static FeatureModel transform(String uvl) throws Exception {
        return new FeatureIdeDeserializer()
                .deserialize(
                        new FeatureIdeSerializer()
                                .serialize(TRANSFORMER.transform(read(uvl), "Test", STRATEGY.ONE_WAY, false)),
                        FeatureIdeFormat.getInstance());
    }

    /** Helper features are always selected with their parent, so the number of configurations is the same too. */
    private static void assertSameConfigurations(String uvl) throws Exception {
        de.vill.model.FeatureModel model = read(uvl);
        Set<Set<String>> expected = UvlConfigurations.of(model);
        FeatureModel result = transform(uvl);
        Set<Set<String>> actual = FeatureIdeConfigurations.of(result);
        assertEquals(expected.size(), actual.size(), uvl);
        assertEquals(expected, withoutHelpers(actual, model), uvl);
        assertEquals(
                expected,
                withoutHelpers(
                        UvlConfigurations.of(TRANSFORMER.transform(result, "Test", STRATEGY.ONE_WAY, false)), model),
                uvl);
    }

    private static Set<Set<String>> withoutHelpers(
            Collection<Set<String>> configurations, de.vill.model.FeatureModel model) {
        return configurations.stream()
                .map(c -> c.stream()
                        .filter(model.getFeatureMap()::containsKey)
                        .collect(Collectors.toCollection(TreeSet::new)))
                .collect(Collectors.toSet());
    }

    /** The tree as text, for example <code>Car(Engine!, Radio)</code> with ! for mandatory features. */
    private static String tree(IFeatureStructure feature) {
        String group = feature.isAlternative() ? "alt" : feature.isOr() ? "or" : "";
        String children = feature.getChildren().stream()
                .map(c -> tree(c) + (feature.isAnd() && c.isMandatory() ? "!" : ""))
                .collect(Collectors.joining(", "));
        return feature.getFeature().getName() + (children.isEmpty() ? "" : group + "(" + children + ")");
    }

    private static String tree(String uvl) throws Exception {
        return tree(transform(uvl).getStructure().getRoot());
    }

    private static String group(String type, String... features) {
        return "\t\t" + type + "\n"
                + List.of(features).stream().map(f -> "\t\t\t" + f + "\n").collect(Collectors.joining());
    }

    private static List<String> constraints(FeatureModel model) {
        return model.getConstraints().stream().map(c -> c.getNode().toString()).toList();
    }

    /** Rules 1.2 to 1.4: a helper is only created if it is needed. */
    @Test
    void groups() throws Exception {
        String car = "features\n\tCar\n";
        assertEquals("Car(E!, R)", tree(car + group("mandatory", "E") + group("optional", "R")));
        assertEquals("Caror(A, B)", tree(car + group("or", "A", "B")));
        assertEquals("Caralt(A, B)", tree(car + group("alternative", "A", "B")));
        assertEquals("Car(A!, B)", tree(car + group("or", "A") + group("optional", "B")));
        assertEquals(
                "Car(Car_ALTERNATIVE_0alt(A, B)!, C)",
                tree(car + group("alternative", "A", "B") + group("optional", "C")));
        assertEquals(
                "Car(Car_OR_0or(A, B)!, Car_OR_1or(C, D)!)", tree(car + group("or", "A", "B") + group("or", "C", "D")));
    }

    @Test
    void helperNameThatExists() throws Exception {
        assertEquals(
                "Car(Car_OR_1or(A, B)!, Car_OR_0)",
                tree("features\n\tCar\n" + group("or", "A", "B") + group("optional", "Car_OR_0")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"or", "alternative", "[1..2]", "[0..1]"})
    void severalGroups(String type) throws Exception {
        assertSameConfigurations("features\n\tCar\n" + group(type, "A", "B", "C") + group("alternative", "D", "E")
                + group("optional", "F") + group(type, "G", "H", "I"));
    }

    @Test
    void abstractAndHiddenFeatures() throws Exception {
        FeatureModel model = transform("features\n\tCar {abstract true}\n" + group("optional", "A {hidden true}", "B"));
        assertTrue(model.getFeature("Car").getStructure().isAbstract());
        assertTrue(model.getFeature("A").getStructure().isHidden());
        assertTrue(!model.getFeature("B").getStructure().isAbstract()
                && !model.getFeature("B").getStructure().isHidden());
    }

    /** Rule 1.5: these are the same as another group. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "[1..1] | Caralt(A, B, C)",
                "[1..3] | Caror(A, B, C)",
                "[0..3] | Car(A, B, C)",
                "[3..3] | Car(A!, B!, C!)"
            })
    void cardinalityOfAnotherGroup(String cardinality, String expected) throws Exception {
        String uvl = "features\n\tCar\n" + group(cardinality, "A", "B", "C");
        assertEquals(expected, tree(uvl));
        assertEquals(List.of(), constraints(transform(uvl)));
        assertSameConfigurations(uvl);
    }

    /** Rule 1.5: all others get constraints. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '"',
            value = {
                "[0..1] | \"atmost1(A, B, C)\"",
                "[1..2] | \"Car => A | B | C; -(A & B & C)\"",
                "[2..3] | \"Car => A | B; Car => A | C; Car => B | C\"",
                "[0..2] | -(A & B & C)"
            })
    void otherCardinality(String cardinality, String expected) throws Exception {
        String uvl = "features\n\tCar\n" + group(cardinality, "A", "B", "C");
        assertEquals("Car(A, B, C)", tree(uvl));
        assertEquals(expected, String.join("; ", constraints(transform(uvl))));
        assertSameConfigurations(uvl);
    }

    /** At most 15 of 30 features need far too many constraints, but the features are still there. */
    @Test
    void largeCardinality() throws Exception {
        String[] features = IntStream.range(0, 30).mapToObj(i -> "F" + i).toArray(String[]::new);
        FeatureModel model = transform("features\n\tCar\n" + group("[1..15]", features));
        assertEquals(31, model.getNumberOfFeatures());
        assertEquals(1, model.getConstraintCount());
    }

    /** Rule 2.1, also with more than two parts. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "A",
                "!A",
                "A => B",
                "A <=> !B",
                "A | B | C",
                "A & !B & C",
                "A => B | C | D",
                "!(A | B)",
                "(A => B) | C & D",
                "(A <=> B) <=> (C <=> D)",
                "!(A => B)"
            })
    void constraint(String constraint) throws Exception {
        String uvl =
                "features\n\tCar\n" + group("optional", "A", "B", "C", "D") + "constraints\n\t" + constraint + "\n";
        assertEquals(1, transform(uvl).getConstraintCount());
        assertSameConfigurations(uvl);
    }

    @Test
    void constraintAtFeature() throws Exception {
        String uvl = "features\n\tCar\n" + group("optional", "A", "B {constraint B => A}");
        assertEquals(List.of("B => A"), constraints(transform(uvl)));
        assertSameConfigurations(uvl);
    }

    /** Other plugins create constraints that refer to a feature by its name only. */
    @Test
    void constraintWithNames() throws Exception {
        de.vill.model.FeatureModel model = read("features\n\tCar\n" + group("optional", "A {active true}", "B"));
        model.getOwnConstraints()
                .add(new ImplicationConstraint(TraVarTUtils.createLiteral("A"), TraVarTUtils.createLiteral("B")));
        model.getOwnConstraints()
                .add(new ImplicationConstraint(
                        TraVarTUtils.createLiteral("B"), TraVarTUtils.createLiteral("A.active")));
        assertEquals(List.of("A => B"), constraints(TRANSFORMER.transform(model, "Test", STRATEGY.ONE_WAY, false)));
    }

    /** Such a constraint is left out completely, all others are kept. */
    @ParameterizedTest
    @ValueSource(strings = {"A => N > 3", "A.active => B", "B => sum(cost) < 6"})
    void constraintThatFeatureIdeCannotExpress(String constraint) throws Exception {
        String uvl = "features\n\tCar\n" + group("optional", "A {active true, cost 3}", "B", "Integer N")
                + "constraints\n\tA => B\n\t" + constraint + "\n";
        assertEquals(List.of("A => B"), constraints(transform(uvl)));
    }

    @Test
    void randomModels() throws Exception {
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            StringBuilder uvl = new StringBuilder("features\n\tF0\n");
            int[] next = {1};
            randomGroups(random, uvl, "\t\t", 0, next);
            for (int j = 0; j < random.nextInt(3); j++) {
                uvl.append(j == 0 ? "constraints\n\t" : "\t")
                        .append(randomConstraint(random, next[0], 0))
                        .append('\n');
            }
            if (transform(uvl.toString()).getNumberOfFeatures() <= 15) {
                assertSameConfigurations(uvl.toString());
            }
        }
    }

    private static void randomGroups(Random random, StringBuilder uvl, String indentation, int depth, int[] next) {
        int groups = depth == 0 ? 1 + random.nextInt(3) : next[0] < 8 ? random.nextInt(3) : 0;
        for (int i = 0; i < groups; i++) {
            int size = 1 + random.nextInt(3);
            int lower = random.nextInt(size + 1);
            String cardinality = "[" + lower + ".." + Math.max(1, lower + random.nextInt(size - lower + 1)) + "]";
            uvl.append(indentation)
                    .append(List.of("mandatory", "optional", "or", "alternative", cardinality)
                            .get(random.nextInt(5)))
                    .append('\n');
            for (int j = 0; j < size; j++) {
                uvl.append(indentation).append("\tF").append(next[0]++).append('\n');
                randomGroups(random, uvl, indentation + "\t\t", depth + 1, next);
            }
        }
    }

    private static String randomConstraint(Random random, int features, int depth) {
        int type = depth > 1 ? 0 : random.nextInt(6);
        if (type == 0) {
            return "F" + random.nextInt(features);
        }
        List<String> parts = IntStream.range(0, 3)
                .mapToObj(i -> "(" + randomConstraint(random, features, depth + 1) + ")")
                .toList();
        return switch (type) {
            case 1 -> "!" + parts.getFirst();
            case 2 -> parts.get(0) + " => " + parts.get(1);
            case 3 -> parts.get(0) + " <=> " + parts.get(1);
            case 4 -> String.join(" | ", parts);
            default -> String.join(" & ", parts);
        };
    }
}
