package de.kit.kastel.travart.fide;

import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Lists all valid configurations of a small FeatureIDE model, independent of the transformation. */
final class FeatureIdeConfigurations {

    private FeatureIdeConfigurations() {}

    static Set<Set<String>> of(FeatureModel model) {
        List<String> names = model.getFeatures().stream().map(IFeature::getName).toList();
        List<Set<String>> result = new ArrayList<>();
        for (long selection = 0; selection < 1L << names.size(); selection++) {
            Set<String> selected = new TreeSet<>();
            for (int i = 0; i < names.size(); i++) {
                if ((selection >> i) % 2 == 1) {
                    selected.add(names.get(i));
                }
            }
            if (isValid(model, selected)) {
                result.add(selected);
            }
        }
        return Set.copyOf(result);
    }

    static boolean isValid(FeatureModel model, Set<String> selected) {
        Map<Object, Boolean> values = new HashMap<>();
        model.getFeatures().forEach(f -> values.put(f.getName(), selected.contains(f.getName())));
        return selected.contains(model.getStructure().getRoot().getFeature().getName())
                && model.getFeatures().stream().allMatch(f -> isMet(f.getStructure(), selected))
                && model.getConstraints().stream().allMatch(c -> c.getNode().getValue(values));
    }

    private static boolean isMet(IFeatureStructure feature, Set<String> selected) {
        Set<String> children = feature.getChildren().stream()
                .map(c -> c.getFeature().getName())
                .filter(selected::contains)
                .collect(Collectors.toSet());
        if (!selected.contains(feature.getFeature().getName())) {
            return children.isEmpty();
        }
        if (feature.isAlternative()) {
            return children.size() == 1;
        }
        if (feature.isOr()) {
            return !children.isEmpty();
        }
        return feature.getChildren().stream()
                .filter(IFeatureStructure::isMandatory)
                .allMatch(c -> children.contains(c.getFeature().getName()));
    }
}
