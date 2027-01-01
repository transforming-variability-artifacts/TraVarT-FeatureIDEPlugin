package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.kit.kastel.travart.fide.io.FeatureIdeSerializer;
import de.kit.kastel.travart.fide.transformation.FeatureIdeModelTransformer;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The properties that ROUNDTRIP writes, and how they restore a UVL model (rule 3.1). */
class FeatureIdeMetadataTest {

    private static final FeatureIdeModelTransformer TRANSFORMER = new FeatureIdeModelTransformer();

    private static final String CAR = """
			features
				Car {cost 5}
					alternative
						Gas
						Electric
					optional
						Integer Doors {default 4}
						"Child seat" cardinality [1..3] {hidden true}
						Spoiler {parts {left 1, right 2}, description 'Only for show', abstract true}
					[1..2]
						A
						B
						C
			constraints
				A => B
				Gas => Doors > 2
			""";

    private static String write(String uvl, STRATEGY strategy) throws Exception {
        return new FeatureIdeSerializer()
                .serialize(TRANSFORMER.transform(
                        new UVLDeserializer().deserialize(uvl, UVLSerializer.UVL_FORMAT), "Test", strategy, false));
    }

    private static String write(String uvl) throws Exception {
        return write(uvl, STRATEGY.ROUNDTRIP);
    }

    private static FeatureModel parse(String xml) throws Exception {
        return new FeatureIdeDeserializer().deserialize(xml, FeatureIdeFormat.getInstance());
    }

    private static de.vill.model.FeatureModel read(String xml) throws Exception {
        return TRANSFORMER.transform(parse(xml), "Test", STRATEGY.ROUNDTRIP, false);
    }

    private static String toUvl(de.vill.model.FeatureModel model) throws Exception {
        return new UVLSerializer()
                .serialize(model)
                .lines()
                .filter(l -> !l.isBlank())
                .map(l -> l.replace("        ", "\t"))
                .collect(Collectors.joining("\n", "", "\n"));
    }

    private static String properties(String xml) {
        return xml.lines()
                .map(String::strip)
                .filter(l -> l.startsWith("<property"))
                .map(l -> l.replace("<property data-type=\"travart\" key=", ""))
                .collect(Collectors.joining("\n"));
    }

    /** A changed file has the same configurations, helpers can be missing. */
    private static void assertSameConfigurations(String xml) throws Exception {
        de.vill.model.FeatureModel uvl = read(xml);
        Set<Set<String>> expected = FeatureIdeConfigurations.of(parse(xml));
        Set<Set<String>> actual = UvlConfigurations.of(uvl);
        assertEquals(expected.size(), actual.size(), uvl::toString);
        assertEquals(
                expected.stream()
                        .map(c -> c.stream()
                                .filter(uvl.getFeatureMap()::containsKey)
                                .collect(Collectors.toSet()))
                        .collect(Collectors.toSet()),
                actual,
                uvl::toString);
    }

    private static String group(String type, String... features) {
        return "\t\t" + type + "\n"
                + List.of(features).stream().map(f -> "\t\t\t" + f + "\n").collect(Collectors.joining());
    }

    @Test
    void modelIsRestored() throws Exception {
        String xml = write(CAR);
        assertEquals(CAR, toUvl(read(xml)));
        assertEquals(xml, write(toUvl(read(xml))));
    }

    @Test
    void onlyRoundTripUsesMetadata() throws Exception {
        assertEquals("", properties(write(CAR, STRATEGY.ONE_WAY)));
        de.vill.model.FeatureModel model = TRANSFORMER.transform(parse(write(CAR)), "Test", STRATEGY.ONE_WAY, false);
        assertTrue(model.getFeatureMap().containsKey("Car_ALTERNATIVE_0"));
        assertTrue(model.getFeatureMap().get("Doors").getAttributes().isEmpty());
    }

    /** Everything in this model has a counterpart in FeatureIDE. */
    @Test
    void metadataIsOnlyWrittenIfNeeded() throws Exception {
        String uvl = "features\n\tCar {abstract true}\n" + group("mandatory", "A {hidden true}")
                + group("optional", "B {description 'Text'}", "C") + "constraints\n\tB => C\n";
        assertEquals("", properties(write(uvl)));
        assertEquals(uvl, toUvl(read(write(uvl))));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Boolean A",
                "Real A {cost 80}",
                "A cardinality [0..2]",
                "A {abstract false}",
                "A {description 5}",
                "A {text 'x < y & \"z\"'}",
                "A {list [1, 2], nested {b true}}"
            })
    void feature(String feature) throws Exception {
        String uvl = "features\n\tCar\n" + group("optional", feature, "B");
        assertEquals(uvl, toUvl(read(write(uvl))));
    }

    @Test
    void severalGroupsWithTheSameCardinality() throws Exception {
        String uvl = "features\n\tCar\n" + group("[0..1]", "A", "B") + group("[0..1]", "C", "D")
                + group("[2..3]", "E", "F", "G");
        assertEquals("""
				"group" value="[0..1]"/>
				"group" value="[0..1]"/>
				"group" value="[0..1] 2"/>
				"group" value="[0..1] 2"/>
				"group" value="[2..3]"/>
				"group" value="[2..3]"/>
				"group" value="[2..3]"/>""", properties(write(uvl)));
        assertEquals(uvl, toUvl(read(write(uvl))));
        assertSameConfigurations(write(uvl));
    }

    /** What can be changed in FeatureIDE is not overwritten. */
    @Test
    void changedFeature() throws Exception {
        String xml = write("features\n\tCar\n" + group("optional", "A {abstract true, description 'Old', cost 3}"))
                .replace("abstract=\"true\" name=\"A\"", "hidden=\"true\" name=\"New\"")
                .replace(">Old<", ">New text<");
        assertEquals(
                "features\n\tCar\n" + group("optional", "New {cost 3, hidden true, description 'New text'}"),
                toUvl(read(xml)));
    }

    /** The helper is only removed if it is still one. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "abstract=\"true\" mandatory=\"true\" name=\"Car_OR_0\" | abstract=\"true\" name=\"Car_OR_0\"",
                "abstract=\"true\" mandatory=\"true\" name=\"Car_OR_0\" | mandatory=\"true\" name=\"Car_OR_0\"",
                "abstract=\"true\" mandatory=\"true\" name=\"Car_OR_0\" | abstract=\"true\" hidden=\"true\" mandatory=\"true\" name=\"Car_OR_0\"",
                "<var>C</var> | <var>Car_OR_0</var>"
            })
    void changedHelper(String before, String after) throws Exception {
        String xml =
                write("features\n\tCar\n" + group("or", "A", "B") + group("optional", "C") + "constraints\n\tC => A\n");
        assertTrue(xml.contains(before), xml);
        assertFalse(read(xml).getFeatureMap().containsKey("Car_OR_0"));
        String changed = xml.replace(before, after);
        assertTrue(read(changed).getFeatureMap().containsKey("Car_OR_0"), changed);
        assertSameConfigurations(changed);
    }

    /** The user can change the group in FeatureIDE from or to alternative. */
    @Test
    void helperWithAnotherGroup() throws Exception {
        String xml = write("features\n\tCar\n" + group("or", "A", "B") + group("optional", "C"))
                .replace("<or ", "<alt ")
                .replace("</or>", "</alt>");
        assertEquals("features\n\tCar\n" + group("alternative", "A", "B") + group("optional", "C"), toUvl(read(xml)));
        assertSameConfigurations(xml);
    }

    /** The group is only restored if all of its constraints are still there. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "<feature name=\"A\"> | <feature mandatory=\"true\" name=\"A\">",
                "[1..2] | [1..1]",
                "[1..2] | [2..1]",
                "[1..2] | x",
                "<not> | <not><not>",
                "name=\"B\" | name=\"Bx\""
            })
    void changedGroup(String before, String after) throws Exception {
        String xml = write("features\n\tCar\n" + group("[1..2]", "A", "B", "C"));
        assertTrue(xml.contains(before), xml);
        assertEquals(0, read(xml).getConstraints().size());
        String changed = xml.replace(before, after).replace("<not><not>", "<not><var>A</var></not></rule><rule><not>");
        if (after.contains("Bx")) {
            changed = xml.replace("<feature name=\"B\">", "<feature name=\"D\"/><feature name=\"B\">")
                    .replace("<var>B</var>", "<var>D</var>");
        }
        assertSameConfigurations(changed);
    }

    /** Another order of the parts has the same meaning. */
    @Test
    void constraintsOfGroupInAnotherOrder() throws Exception {
        String uvl = "features\n\tCar\n" + group("[1..2]", "A", "B", "C");
        String xml = write(uvl)
                .replace("<var>A</var>", "<var>X</var>")
                .replace("<var>C</var>", "<var>A</var>")
                .replace("<var>X</var>", "<var>C</var>");
        assertEquals(uvl, toUvl(read(xml)));
    }

    /** Only the constraints that still fit are added. */
    @Test
    void changedConstraints() throws Exception {
        String xml = write(
                "features\n\tCar\n" + group("optional", "A", "Integer N") + "constraints\n\tA => N > 3\n\tN != 5\n");
        String changed = xml.replace("A =&gt; N &gt; 3", "X =&gt; N &gt; 3");
        assertFalse(changed.equals(xml), xml);
        assertEquals(
                List.of("N != 5"),
                read(changed).getConstraints().stream().map(Object::toString).toList());
    }
}
