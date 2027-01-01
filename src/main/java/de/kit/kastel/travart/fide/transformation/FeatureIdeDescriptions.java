package de.kit.kastel.travart.fide.transformation;

import at.jku.cps.travart.core.helpers.TraVarTUtils;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.vill.model.Feature;

/** The description of a FeatureIDE feature is an attribute in UVL. */
final class FeatureIdeDescriptions {

    static final String DESCRIPTION_ATTRIBUTE = "description";

    private static final String LINE_BREAK = "\\n";

    private FeatureIdeDescriptions() {}

    static void addToFeature(final IFeature source, final Feature feature) {
        String description = source.getProperty().getDescription();
        if (description != null && !description.isBlank()) {
            TraVarTUtils.addAttribute(feature, DESCRIPTION_ATTRIBUTE, toUvlText(description));
        }
    }

    static void addToFeatureIde(final Feature source, final IFeature feature) {
        Object description = TraVarTUtils.getAttributeValue(source, DESCRIPTION_ATTRIBUTE);
        if (description != null) {
            feature.getProperty().setDescription(description.toString().replace(LINE_BREAK, "\n"));
        }
    }

    /**
     * UVL texts cannot contain a single quote or a line break. Remove the quote when
     * the UVL library can write it (issue 7 in the project notes).
     */
    private static String toUvlText(String text) {
        return text.replace('\'', '\u2019').replace("\r", "").replace("\n", LINE_BREAK);
    }
}
