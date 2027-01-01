package de.kit.kastel.travart.fide;

import at.jku.cps.travart.core.common.IStatistics;
import de.ovgu.featureide.fm.core.base.IFeature;
import de.ovgu.featureide.fm.core.base.IFeatureStructure;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;
import java.util.function.Predicate;
import org.apache.logging.log4j.Logger;

/** Counts the features and the constraints of a FeatureIDE model. */
public class FeatureIdeStatistics implements IStatistics<FeatureModel> {

    private static FeatureIdeStatistics instance;

    private FeatureIdeStatistics() {}

    /** Returns the only object of this class. */
    public static FeatureIdeStatistics getInstance() {
        if (instance == null) {
            instance = new FeatureIdeStatistics();
        }
        return instance;
    }

    @Override
    public int getVariabilityElementsCount(FeatureModel model) {
        return model.getNumberOfFeatures();
    }

    @Override
    public int getConstraintsCount(FeatureModel model) {
        return model.getConstraintCount();
    }

    @Override
    public void logModelStatistics(Logger logger, FeatureModel model) {
        logger.info("Root Name: {}", model.getStructure().getRoot().getFeature().getName());
        logger.info("#Features: {}", getVariabilityElementsCount(model));
        logger.info("#Abstract Features: {}", count(model, IFeatureStructure::isAbstract));
        logger.info("#Mandatory Features: {}", count(model, FeatureIdeStatistics::isMandatory));
        logger.info("#Optional Features: {}", count(model, FeatureIdeStatistics::isOptional));
        logger.info("#Or groups: {}", count(model, f -> f.hasChildren() && f.isOr()));
        logger.info("#Xor groups: {}", count(model, f -> f.hasChildren() && f.isAlternative()));
        logger.info("#Constraints: {}", getConstraintsCount(model));
        logger.info("Tree height: {}", computeHeight(model.getStructure().getRoot()));
    }

    private static long count(FeatureModel model, Predicate<IFeatureStructure> condition) {
        return model.getFeatures().stream()
                .map(IFeature::getStructure)
                .filter(condition)
                .count();
    }

    /** FeatureIDE also calls the children of or and alternative groups mandatory, UVL does not. */
    private static boolean isMandatory(IFeatureStructure feature) {
        return feature.isRoot() || feature.getParent().isAnd() && feature.isMandatorySet();
    }

    private static boolean isOptional(IFeatureStructure feature) {
        return !feature.isRoot() && feature.getParent().isAnd() && !feature.isMandatorySet();
    }

    private static int computeHeight(IFeatureStructure feature) {
        return feature.getChildren().stream()
                .mapToInt(child -> 1 + computeHeight(child))
                .max()
                .orElse(0);
    }
}
