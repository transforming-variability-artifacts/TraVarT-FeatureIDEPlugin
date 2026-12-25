package de.kit.kastel.travart.fide;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.Test;

import at.jku.cps.travart.core.FeatureModelStatistics;
import at.jku.cps.travart.core.common.IModelTransformer.STRATEGY;
import at.jku.cps.travart.core.io.UVLDeserializer;
import at.jku.cps.travart.core.io.UVLSerializer;
import de.kit.kastel.travart.fide.transformation.FeatureIdeModelTransformer;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;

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

	private final FeatureIdeStatistics statistics = FeatureIdeStatistics.getInstance();

	private static de.vill.model.FeatureModel uvlModel() throws Exception {
		return new UVLDeserializer().deserialize(MODEL, UVLSerializer.UVL_FORMAT);
	}

	private static FeatureModel featureIdeModel() throws Exception {
		return new FeatureIdeModelTransformer().transformInner(uvlModel(), "Test", STRATEGY.ONE_WAY);
	}

	@Test
	void countsFeaturesAndConstraints() throws Exception {
		assertEquals(9, statistics.getVariabilityElementsCount(featureIdeModel()));
		assertEquals(2, statistics.getConstraintsCount(featureIdeModel()));
	}

	@Test
	void countsTheSameAsTheUvlStatistics() throws Exception {
		final FeatureModelStatistics uvlStatistics = new FeatureModelStatistics();
		assertEquals(uvlStatistics.getVariabilityElementsCount(uvlModel()),
				statistics.getVariabilityElementsCount(featureIdeModel()));
		assertEquals(uvlStatistics.getConstraintsCount(uvlModel()), statistics.getConstraintsCount(featureIdeModel()));
	}

	@Test
	void logsAllStatistics() throws Exception {
		final Map<String, String> values = new HashMap<>();
		final Logger logger = (Logger) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Logger.class},
				(proxy, method, args) -> {
					values.put(((String) args[0]).replace(": {}", ""), String.valueOf(args[1]));
					return null;
				});
		statistics.logModelStatistics(logger, featureIdeModel());
		assertEquals(Map.of("Root Name", "Root", "#Features", "9", "#Abstract Features", "1", "#Mandatory Features", "2",
				"#Optional Features", "2", "#Or groups", "1", "#Xor groups", "1", "#Constraints", "2", "Tree height", "2"),
				values);
	}
}
