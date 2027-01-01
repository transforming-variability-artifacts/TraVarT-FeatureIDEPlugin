/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla,
 * Public License, v. 2.0. If a copy of the MPL was not distributed
 * with this file, You can obtain one at
 * https://mozilla.org/MPL/2.0/.
 *
 * Contributors:
 * 	@author Kaan Berk Yaman
 * 	@author Kevin Feichtinger
 *
 * Copyright 2024 Karlsruhe Institute of Technology (KIT)
 * KASTEL - Dependability of Software-intensive Systems
 * All rights reserved
 *******************************************************************************/
package de.kit.kastel.travart.fide.io;

import at.jku.cps.travart.core.common.Format;
import at.jku.cps.travart.core.common.IDeserializer;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import de.kit.kastel.travart.fide.factory.impl.FeatureIdeFactory;
import de.ovgu.featureide.fm.core.base.impl.DefaultFeatureModelFactory;
import de.ovgu.featureide.fm.core.base.impl.FMFactoryManager;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import de.ovgu.featureide.fm.core.io.Problem;
import de.ovgu.featureide.fm.core.io.Problem.Severity;
import de.ovgu.featureide.fm.core.io.manager.FileHandler;
import de.ovgu.featureide.fm.core.io.xml.XmlFeatureModelFormat;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reads FeatureIDE files. An invalid part is never skipped: when a feature or
 * constraint would be lost, reading stops with an error.
 */
public class FeatureIdeDeserializer implements IDeserializer<FeatureModel> {

    private static final Logger LOGGER = LogManager.getLogger();

    /** FeatureIDE only reports a warning, but leaves out a feature or constraint. */
    private static final Set<String> SERIOUS_WARNINGS = Set.of(
            "Unknown feature type",
            "Unknown constraint type",
            "Unknown constraint node",
            "Missing elements",
            "Too many elements");

    private static final String EXTENDED_MODEL = "<extendedFeatureModel";

    @Override
    public FeatureModel deserialize(String serial, Format format) throws NotSupportedVariabilityTypeException {
        FeatureModel model = FeatureIdeFactory.getInstance().create();
        // Without it, FeatureIDE prints an exception for every file
        FMFactoryManager.getInstance().addExtension(DefaultFeatureModelFactory.getInstance());
        List<Problem> problems = FileHandler.loadFromString(serial, model, new XmlFeatureModelFormat());
        List<Problem> errors =
                problems.stream().filter(FeatureIdeDeserializer::isSerious).toList();
        if (!errors.isEmpty()) {
            String reason = serial.contains(EXTENDED_MODEL)
                    ? "extended feature models with attributes are not supported"
                    : errors.stream()
                            .map(FeatureIdeDeserializer::toText)
                            .distinct()
                            .collect(Collectors.joining("; "));
            throw new NotSupportedVariabilityTypeException("Invalid FeatureIDE model: " + reason);
        }
        problems.stream()
                .map(FeatureIdeDeserializer::toText)
                .distinct()
                .forEach(p -> LOGGER.warn("Problem in the FeatureIDE model: {}", p));
        if (model.getFeatures().stream().anyMatch(f -> f.getName().isBlank())) {
            throw new NotSupportedVariabilityTypeException(
                    "Invalid FeatureIDE model: there is a feature without a name");
        }
        return model;
    }

    private static boolean isSerious(Problem problem) {
        return problem.severity == Severity.ERROR || SERIOUS_WARNINGS.stream().anyMatch(problem.message::startsWith);
    }

    private static String toText(Problem problem) {
        return problem.line > 0 ? "line " + problem.line + ": " + problem.message : problem.message;
    }

    @Override
    public Iterable<Format> supportedFormats() {
        return List.of(FeatureIdeFormat.getInstance());
    }
}
