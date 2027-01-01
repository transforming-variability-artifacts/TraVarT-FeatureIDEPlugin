package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.kit.kastel.travart.fide.transformation.FeatureIdeModelTransformer;
import de.ovgu.featureide.fm.core.base.impl.Constraint;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.util.ArrayList;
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
import org.prop4j.Literal;

/** The rules in <code>docs/FeatureIDEToUVL.md</code>. */
class FeatureIdeToUvlTest {

    private static final String OPTIONAL_FEATURES = """
			<and mandatory="true" name="Car">
				<feature name="A"/>
				<feature name="B"/>
				<feature name="C"/>
				<feature name="D"/>
			</and>
			""";

    private static FeatureModel read(String structure, String... constraints) throws Exception {
        return new FeatureIdeDeserializer()
                .deserialize(
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<featureModel><struct>" + structure
                                + "</struct><constraints>"
                                + List.of(constraints).stream()
                                        .map(c -> "<rule>" + c + "</rule>")
                                        .collect(Collectors.joining())
                                + "</constraints></featureModel>",
                        FeatureIdeFormat.getInstance());
    }

    private static de.vill.model.FeatureModel transform(FeatureModel model) throws Exception {
        return new FeatureIdeModelTransformer().transform(model, "Test", STRATEGY.ONE_WAY, false);
    }

    /** The UVL model as text without empty lines. */
    private static String toUvl(FeatureModel model) throws Exception {
        return new UVLSerializer()
                .serialize(transform(model))
                .lines()
                .filter(l -> !l.isBlank())
                .map(l -> l.replace("        ", "\t"))
                .collect(Collectors.joining("\n", "", "\n"));
    }

    /** Also after the UVL model was written and read again. */
    private static void assertSameConfigurations(FeatureModel model) throws Exception {
        Set<Set<String>> expected = FeatureIdeConfigurations.of(model);
        de.vill.model.FeatureModel uvl = transform(model);
        assertEquals(expected, UvlConfigurations.of(uvl), uvl::toString);
        assertEquals(
                expected,
                UvlConfigurations.of(new UVLDeserializer().deserialize(uvl.toString(), UVLSerializer.UVL_FORMAT)),
                uvl::toString);
    }

    /** Rules 1.1 to 1.4. */
    @Test
    void structure() throws Exception {
        FeatureModel model = read("""
				<and abstract="true" mandatory="true" name="Car">
					<feature name="Radio"/>
					<alt mandatory="true" name="Engine">
						<feature name="Gas"/>
						<feature name="Electric"/>
					</alt>
					<or hidden="true" name="Child seat">
						<feature name="Left"/>
						<feature mandatory="true" name="Right"/>
					</or>
				</and>
				""");
        assertEquals("""
				features
					Car {abstract true}
						optional
							Radio
							"Child seat" {hidden true}
								or
									Left
									Right
						mandatory
							Engine
								alternative
									Gas
									Electric
				""", toUvl(model));
        assertSameConfigurations(model);
    }

    /** Such a group needs its only feature. */
    @ParameterizedTest
    @ValueSource(strings = {"or", "alt"})
    void groupWithOneFeature(String group) throws Exception {
        FeatureModel model =
                read("<" + group + " mandatory=\"true\" name=\"Car\"><feature name=\"A\"/></" + group + ">");
        assertEquals("features\n\tCar\n\t\tmandatory\n\t\t\tA\n", toUvl(model));
        assertSameConfigurations(model);
    }

    /** Rules 2.1 to 2.3. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '"',
            value = {
                "<var>A</var> | A",
                "<not><var>A</var></not> | !A",
                "<imp><var>A</var><var>B</var></imp> | A => B",
                "<eq><var>A</var><not><var>B</var></not></eq> | A <=> !B",
                "<disj><var>A</var><var>B</var><var>C</var></disj> | \"A | B | C\"",
                "<conj><var>A</var><not><var>B</var></not><var>C</var><var>D</var></conj> | A & !B & C & D",
                "<imp><var>A</var><disj><var>B</var><var>C</var><var>D</var></disj></imp> | \"A => B | C | D\"",
                "<disj><imp><var>A</var><var>B</var></imp><conj><var>C</var><var>D</var></conj></disj> | \"(A => B) | C & D\"",
                "<not><disj><var>A</var><var>B</var></disj></not> | \"!(A | B)\"",
                "<disj><var>A</var></disj> | A",
                "<atmost1><var>A</var><var>B</var></atmost1> | !(A & B)",
                "<atmost1><var>A</var><var>B</var><var>C</var></atmost1> | !(A & B) & !(A & C) & !(B & C)"
            })
    void constraint(String xml, String expected) throws Exception {
        FeatureModel model = read(OPTIONAL_FEATURES, xml);
        // The released UVL library writes !(A) instead of !A
        assertEquals(
                expected,
                transform(model).getOwnConstraints().getFirst().toString().replaceAll("!\\((\\w+)\\)", "!$1"));
        assertSameConfigurations(model);
    }

    @Test
    void constraintWithUnknownFeature() throws Exception {
        FeatureModel model = read(OPTIONAL_FEATURES);
        model.addConstraint(new Constraint(model, new Literal("Unknown")));
        String message = assertThrows(NotSupportedVariabilityTypeException.class, () -> transform(model))
                .getMessage();
        assertTrue(message.contains("Unknown"), message);
    }

    /** Rule 1.5. */
    @Test
    void namesThatAreNotPossibleInUvl() throws Exception {
        FeatureModel model = read("""
				<and mandatory="true" name="Linux 2.6">
					<feature name="a.b"/>
					<feature name="a_b"/>
					<feature name="5"/>
				</and>
				""", "<imp><var>a.b</var><var>a_b</var></imp>");
        de.vill.model.FeatureModel uvl = transform(model);
        assertEquals(
                Set.of("Linux 2_6", "a_b_2", "a_b", "5"), uvl.getFeatureMap().keySet());
        assertEquals("a_b_2 => a_b", uvl.getOwnConstraints().getFirst().toString());
        assertEquals(
                FeatureIdeConfigurations.of(model).size(),
                UvlConfigurations.of(uvl).size());
    }

    /** Rule 1.6: UVL texts cannot contain a single quote or a line break. */
    @Test
    void descriptions() throws Exception {
        FeatureModel model = read("""
				<and mandatory="true" name="Car">
					<description>All parts of a "car": [1..2]; {x}</description>
					<feature name="A">
						<description>
							The driver's seat
							is always there
						</description>
					</feature>
					<feature name="B">
						<description>
						</description>
					</feature>
				</and>
				""");
        assertEquals("""
				features
					Car {description 'All parts of a "car": [1..2]; {x}'}
						optional
							A {description 'The driver’s seat\\nis always there'}
							B
				""", toUvl(model));

        de.vill.model.FeatureModel uvl = new UVLDeserializer().deserialize(toUvl(model), UVLSerializer.UVL_FORMAT);
        FeatureModel back = new FeatureIdeModelTransformer().transform(uvl, "Test", STRATEGY.ONE_WAY, false);
        assertEquals(
                "The driver’s seat\nis always there",
                back.getFeature("A").getProperty().getDescription());
        assertEquals(
                "All parts of a \"car\": [1..2]; {x}",
                back.getFeature("Car").getProperty().getDescription());
    }

    /** Random models with all kinds of groups and constraints. */
    @Test
    void randomModels() throws Exception {
        Random random = new Random(1);
        for (int i = 0; i < 300; i++) {
            int[] next = {0};
            String structure = randomFeature(random, 0, next);
            List<String> names =
                    IntStream.range(0, next[0]).mapToObj(n -> "F" + n).toList();
            assertSameConfigurations(read(
                    structure,
                    IntStream.range(0, random.nextInt(3))
                            .mapToObj(n -> randomConstraint(random, names, 0))
                            .toArray(String[]::new)));
        }
    }

    private static String randomFeature(Random random, int depth, int[] next) {
        String attributes = " name=\"F" + next[0]++ + "\"" + (random.nextBoolean() ? " mandatory=\"true\"" : "")
                + (random.nextInt(4) == 0 ? " abstract=\"true\"" : "");
        int children = depth == 0 ? 3 : depth < 3 && next[0] < 9 ? random.nextInt(3) : 0;
        if (children == 0) {
            return "<feature" + attributes + "/>";
        }
        String group = List.of("and", "or", "alt").get(random.nextInt(3));
        StringBuilder result = new StringBuilder("<" + group + attributes + ">");
        for (int i = 0; i < children; i++) {
            result.append(randomFeature(random, depth + 1, next));
        }
        return result + "</" + group + ">";
    }

    private static String randomConstraint(Random random, List<String> names, int depth) {
        String type = depth > 2
                ? "var"
                : List.of("var", "not", "imp", "eq", "conj", "disj", "atmost1").get(random.nextInt(depth == 0 ? 7 : 6));
        if ("var".equals(type)) {
            return "<var>" + names.get(random.nextInt(names.size())) + "</var>";
        }
        int parts =
                switch (type) {
                    case "not" -> 1;
                    case "imp", "eq" -> 2;
                    default -> 2 + random.nextInt(3);
                };
        // The same constraint twice below "and" or "or" is not useful
        Set<String> children = new TreeSet<>();
        while (children.size() < parts) {
            children.add(randomConstraint(random, names, depth + 1));
        }
        return "<" + type + ">" + String.join("", new ArrayList<>(children)) + "</" + type + ">";
    }
}
