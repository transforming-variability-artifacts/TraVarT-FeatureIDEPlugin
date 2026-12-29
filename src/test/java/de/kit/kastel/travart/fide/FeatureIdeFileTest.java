package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.kit.kastel.travart.fide.io.FeatureIdeSerializer;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;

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
		assertEquals(Set.of("Car", "Engine", "Gas", "Electric", "Radio", "DAB", "FM", "Child seat"),
				model.getFeatures().stream().map(IFeature::getName).collect(Collectors.toSet()));
		assertTrue(structure(model, "Car").isAbstract());
		assertTrue(structure(model, "Car").isAnd());
		assertTrue(structure(model, "Engine").isAlternative());
		assertTrue(structure(model, "Engine").isMandatory());
		assertTrue(structure(model, "Radio").isOr());
		assertFalse(structure(model, "Radio").isMandatory());
		assertTrue(structure(model, "Child seat").isHidden());
		assertEquals(List.of("Electric => DAB | FM | -Child seat"),
				model.getConstraints().stream().map(c -> c.getNode().toString().replaceAll("[()\"]", "")).toList());
	}
}
