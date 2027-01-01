package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.kit.kastel.travart.fide.io.FeatureIdeSerializer;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Reading and writing FeatureIDE files with the FeatureIDE library. */
class FeatureIdeFileTest {

    private static final String MODEL = """
			<?xml version="1.0" encoding="UTF-8"?>
			<featureModel>
				<struct>
					<and abstract="true" mandatory="true" name="Car">
						<alt mandatory="true" name="Engine">
							<feature name="Gas"/>
							<feature name="Electric"/>
						</alt>
						<or name="Radio">
							<feature name="DAB"/>
							<feature name="FM"/>
						</or>
						<feature hidden="true" name="Child seat"/>
					</and>
				</struct>
				<constraints>
					<rule>
						<imp>
							<var>Electric</var>
							<disj>
								<var>DAB</var>
								<var>FM</var>
								<not>
									<var>Child seat</var>
								</not>
							</disj>
						</imp>
					</rule>
				</constraints>
			</featureModel>
			""";

    private static FeatureModel read(String xml) throws Exception {
        return new FeatureIdeDeserializer().deserialize(xml, FeatureIdeFormat.getInstance());
    }

    private static IFeatureStructure structure(FeatureModel model, String feature) {
        return model.getFeature(feature).getStructure();
    }

    /** The model is still the same after it was written and read again. */
    @Test
    void modelIsReadAndWritten() throws Exception {
        FeatureModel model = read(new FeatureIdeSerializer().serialize(read(MODEL)));
        assertEquals(
                Set.of("Car", "Engine", "Gas", "Electric", "Radio", "DAB", "FM", "Child seat"),
                model.getFeatures().stream().map(IFeature::getName).collect(Collectors.toSet()));
        assertTrue(structure(model, "Car").isAbstract());
        assertTrue(structure(model, "Car").isAnd());
        assertTrue(structure(model, "Engine").isAlternative());
        assertTrue(structure(model, "Engine").isMandatory());
        assertTrue(structure(model, "Radio").isOr());
        assertFalse(structure(model, "Radio").isMandatory());
        assertTrue(structure(model, "Child seat").isHidden());
        assertEquals(
                List.of("Electric => DAB | FM | -Child seat"),
                model.getConstraints().stream()
                        .map(c -> c.getNode().toString().replaceAll("[()\"]", ""))
                        .toList());
    }

    private static final String VALID = """
			<?xml version="1.0" encoding="UTF-8"?>
			<featureModel>
				<struct>
					<and mandatory="true" name="Car">
						<feature name="A"/>
						<feature name="B"/>
					</and>
				</struct>
				<constraints>
					<rule>
						<imp>
							<var>A</var>
							<var>B</var>
						</imp>
					</rule>
				</constraints>
			</featureModel>
			""";

    /** Nothing is left out: when a feature or constraint would be lost, reading stops. */
    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "<var>B</var> | <var>X</var> | Feature \"X\" does not exist",
                "name=\"B\" | name=\"A\" | Duplicate entry for feature: A",
                "<feature name=\"B\"/> | <feature name=\"B\"/><xyz name=\"C\"/> | Unknown feature type: xyz",
                "<feature name=\"B\"/> | <feature name=\"B\"/><feature/> | feature without a name",
                "imp> | xor> | Unknown constraint type: xor",
                "</imp> | </imp><var>A</var> | Too many elements",
                "rule> | xyz> | Unknown constraint node: xyz",
                "</featureModel> | '' | XML document structures",
                "featureModel> | html> | Node featureModel not defined",
                "featureModel> | extendedFeatureModel> | extended feature models with attributes are not supported"
            })
    void invalidFile(String before, String after, String expected) throws Exception {
        assertEquals(1, read(VALID).getConstraintCount());
        assertTrue(VALID.contains(before));
        String message = assertThrows(
                        NotSupportedVariabilityTypeException.class, () -> read(VALID.replace(before, after)))
                .getMessage();
        assertTrue(message.startsWith("Invalid FeatureIDE model: ") && message.contains(expected), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Car"})
    void textThatIsNoXml(String text) {
        assertThrows(NotSupportedVariabilityTypeException.class, () -> read(text));
    }

    /** Such an attribute has no meaning, so the model is still read. */
    @Test
    void harmlessProblem() throws Exception {
        assertEquals(
                3, read(VALID.replace("name=\"A\"", "color=\"red\" name=\"A\"")).getNumberOfFeatures());
    }

    /** The FeatureIDE library writes its messages to the console. */
    @Test
    void nothingIsPrinted() throws Exception {
        PrintStream out = System.out;
        PrintStream err = System.err;
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        try (PrintStream stream = new PrintStream(console)) {
            System.setOut(stream);
            System.setErr(stream);
            new FeatureIdeSerializer().serialize(read(MODEL));
        } finally {
            System.setOut(out);
            System.setErr(err);
        }
        assertEquals("", console.toString());
    }
}
