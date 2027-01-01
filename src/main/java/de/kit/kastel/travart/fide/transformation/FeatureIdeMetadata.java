package de.kit.kastel.travart.fide.transformation;

import at.jku.cps.travart.core.helpers.TraVarTUtils;
import at.jku.cps.travart.core.helpers.UVLTexts;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IPropertyContainer;
import de.vill.model.Attribute;
import de.vill.model.Cardinality;
import de.vill.model.Feature;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Stores what FeatureIDE cannot express as properties of the features, so that
 * the way back can restore it. FeatureIDE keeps these properties, but does not
 * use them:
 *
 * <pre>
 * &lt;property data-type="travart" key="feature" value="Real Weight {cost 80}"/&gt;
 * </pre>
 */
final class FeatureIdeMetadata {

    private static final String TYPE = "travart";
    /** The feature as it is written in UVL. */
    private static final String FEATURE = "feature";
    /** The feature is only a helper for a group. */
    private static final String HELPER = "helper";
    /** The feature belongs to a group with this cardinality. */
    private static final String GROUP = "group";
    /** A constraint that FeatureIDE cannot express, at the root. */
    private static final String CONSTRAINT = "constraint";

    private static final Pattern CARDINALITY = Pattern.compile("\\[(\\d{1,9})\\.\\.(\\d{1,10})](?: \\d+)?");

    private FeatureIdeMetadata() {}

    /** Whether the UVL feature has something that a FeatureIDE feature does not have. */
    static boolean isNeeded(final Feature feature) {
        return feature.getFeatureType() != null
                || !hasStandardCardinality(feature)
                || !lostAttributes(feature).isEmpty();
    }

    static boolean hasStandardCardinality(Feature feature) {
        return feature.getCardinality() == null
                || feature.getCardinality().equals(Cardinality.getStandardFeatureCardinality());
    }

    /** The names of all attributes that the way back does not create without metadata. */
    static List<String> lostAttributes(final Feature feature) {
        Feature restored = new Feature(feature.getFeatureName());
        TraVarTUtils.setAbstract(restored, TraVarTUtils.isAbstract(feature));
        TraVarTUtils.setHidden(restored, TraVarTUtils.isHidden(feature));
        Attribute<?> description = feature.getAttributes().get(FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE);
        if (description != null && description.getValue() instanceof String text && !text.isBlank()) {
            restored.getAttributes().put(FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE, description);
        }
        // Constraints at a feature are not lost, they are written like all others
        return feature.getAttributes().keySet().stream()
                .filter(k -> !"constraint".equals(k) && !"constraints".equals(k))
                .filter(k -> !Objects.equals(toText(feature, k), toText(restored, k)))
                .toList();
    }

    private static String toText(Feature feature, String key) {
        Attribute<?> attribute = feature.getAttributes().get(key);
        return attribute == null ? null : attribute.toString(true, "");
    }

    static void addFeature(final IFeature feature, final Feature source) {
        set(feature, FEATURE, UVLTexts.writeFeature(source));
    }

    static Optional<String> getFeature(final IFeature feature) {
        return get(feature, FEATURE);
    }

    /** Restores the type, cardinality and attributes. What FeatureIDE can express is not changed. */
    static void restore(final Feature feature, final Feature original) {
        feature.setFeatureType(original.getFeatureType());
        feature.setCardinality(original.getCardinality());
        Map<String, Attribute<?>> current = new LinkedHashMap<>(feature.getAttributes());
        boolean isAbstract = TraVarTUtils.isAbstract(feature);
        boolean isHidden = TraVarTUtils.isHidden(feature);
        feature.getAttributes().clear();
        original.getAttributes()
                .forEach((key, a) -> feature.getAttributes().put(key, new Attribute<>(key, a.getValue(), feature)));
        if (TraVarTUtils.isAbstract(feature) != isAbstract) {
            TraVarTUtils.setAbstract(feature, isAbstract);
        }
        if (TraVarTUtils.isHidden(feature) != isHidden) {
            TraVarTUtils.setHidden(feature, isHidden);
        }
        Attribute<?> description = current.get(FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE);
        Object originalDescription =
                TraVarTUtils.getAttributeValue(original, FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE);
        if (description == null) {
            feature.getAttributes().remove(FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE);
        } else if (originalDescription == null
                || !originalDescription.toString().equals(description.getValue())) {
            feature.getAttributes().put(FeatureIdeDescriptions.DESCRIPTION_ATTRIBUTE, description);
        }
    }

    static void setHelper(final IFeature feature) {
        set(feature, HELPER, "true");
    }

    static boolean isHelper(final IFeature feature) {
        return get(feature, HELPER).isPresent();
    }

    /** @param number the position, if the feature above has several groups with this cardinality */
    static void addGroup(final IFeature feature, final Cardinality cardinality, final int number) {
        set(
                feature,
                GROUP,
                "[" + cardinality.lower + ".." + cardinality.upper + "]" + (number == 1 ? "" : " " + number));
    }

    static Optional<String> getGroup(final IFeature feature) {
        return get(feature, GROUP);
    }

    /** Returns nothing if the text is not valid. */
    static Optional<Cardinality> toCardinality(final String group) {
        Matcher matcher = CARDINALITY.matcher(group);
        if (!matcher.matches() || Long.parseLong(matcher.group(2)) > Integer.MAX_VALUE) {
            return Optional.empty();
        }
        int lower = Integer.parseInt(matcher.group(1));
        int upper = Integer.parseInt(matcher.group(2));
        return lower > upper ? Optional.empty() : Optional.of(new Cardinality(lower, upper));
    }

    static void addConstraints(final IFeature root, final Collection<String> texts) {
        int number = 1;
        for (String text : texts) {
            set(root, CONSTRAINT + " " + number++, text);
        }
    }

    static List<String> getConstraints(final IFeature root) {
        List<String> result = new ArrayList<>();
        // The order of the properties can be different
        for (int i = 1; get(root, CONSTRAINT + " " + i).isPresent(); i++) {
            get(root, CONSTRAINT + " " + i).ifPresent(result::add);
        }
        return result;
    }

    private static void set(IFeature feature, String key, String value) {
        feature.getCustomProperties().set(key, TYPE, value);
    }

    private static Optional<String> get(IFeature feature, String key) {
        IPropertyContainer properties = feature.getCustomProperties();
        return Optional.ofNullable(properties.get(key, TYPE, null));
    }
}
