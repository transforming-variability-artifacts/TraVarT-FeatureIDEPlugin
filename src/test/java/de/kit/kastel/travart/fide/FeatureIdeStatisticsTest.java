package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;

import at.jku.cps.travart.core.FeatureModelStatistics;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.kit.kastel.travart.fide.io.FeatureIdeDeserializer;
import de.kit.kastel.travart.fide.io.FeatureIdeFormat;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Test;

class FeatureIdeStatisticsTest {

    private static final String MODEL = """
			features
			    Root {abstract}
			        optional
			            A
			                or
			                    A1
			                    A2
			            B
			        mandatory
			            C
			                alternative
			                    C1
			                    C2
			                    C3
			constraints
			    A => B
			    A1 | C1
			""";

    /** The same model as a FeatureIDE file, so that the statistics do not depend on the transformation. */
    private static final String FEATURE_IDE_MODEL = """
			<?xml version="1.0" encoding="UTF-8"?>
			<featureModel>
				<struct>
					<and abstract="true" mandatory="true" name="Root">
						<or name="A">
							<feature name="A1"/>
							<feature name="A2"/>
						</or>
						<feature name="B"/>
						<alt mandatory="true" name="C">
							<feature name="C1"/>
							<feature name="C2"/>
							<feature name="C3"/>
						</alt>
					</and>
				</struct>
				<constraints>
					<rule>
						<imp>
							<var>A</var>
							<var>B</var>
						</imp>
					</rule>
					<rule>
						<disj>
							<var>A1</var>
							<var>C1</var>
						</disj>
					</rule>
				</constraints>
			</featureModel>
			""";

    private final FeatureIdeStatistics statistics = FeatureIdeStatistics.getInstance();

    private static de.vill.model.FeatureModel uvlModel() throws Exception {
        return new UVLDeserializer().deserialize(MODEL, UVLSerializer.UVL_FORMAT);
    }

    private static FeatureModel featureIdeModel() throws Exception {
        return new FeatureIdeDeserializer().deserialize(FEATURE_IDE_MODEL, FeatureIdeFormat.getInstance());
    }

    @Test
    void countsFeaturesAndConstraints() throws Exception {
        assertEquals(9, statistics.getVariabilityElementsCount(featureIdeModel()));
        assertEquals(2, statistics.getConstraintsCount(featureIdeModel()));
    }

    @Test
    void countsTheSameAsTheUvlStatistics() throws Exception {
        final FeatureModelStatistics uvlStatistics = new FeatureModelStatistics();
        assertEquals(
                uvlStatistics.getVariabilityElementsCount(uvlModel()),
                statistics.getVariabilityElementsCount(featureIdeModel()));
        assertEquals(uvlStatistics.getConstraintsCount(uvlModel()), statistics.getConstraintsCount(featureIdeModel()));
    }

    @Test
    void logsAllStatistics() throws Exception {
        final Map<String, String> values = new HashMap<>();
        final Logger logger = (Logger) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Logger.class}, (proxy, method, args) -> {
                    values.put(((String) args[0]).replace(": {}", ""), String.valueOf(args[1]));
                    return null;
                });
        statistics.logModelStatistics(logger, featureIdeModel());
        assertEquals(
                Map.of(
                        "Root Name",
                        "Root",
                        "#Features",
                        "9",
                        "#Abstract Features",
                        "1",
                        "#Mandatory Features",
                        "2",
                        "#Optional Features",
                        "2",
                        "#Or groups",
                        "1",
                        "#Xor groups",
                        "1",
                        "#Constraints",
                        "2",
                        "Tree height",
                        "2"),
                values);
    }
}
