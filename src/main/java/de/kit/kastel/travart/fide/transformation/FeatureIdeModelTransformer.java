/*******************************************************************************
 * This Source Code Form is subject to the terms of the Mozilla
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
package de.kit.kastel.travart.fide.transformation;

import at.jku.cps.travart.core.common.IStatistics;
import at.jku.cps.travart.core.exception.NotSupportedVariabilityTypeException;
import at.jku.cps.travart.core.transformation.AbstractBenchmarkingTransformer;
import de.kit.kastel.travart.fide.FeatureIdeStatistics;
import de.ovgu.featureide.fm.core.base.impl.FeatureModel;

public class FeatureIdeModelTransformer extends AbstractBenchmarkingTransformer<FeatureModel> {

	@Override
	// Use FQN de.vill.model.FeatureModel when referring to UVL feature model format
	public FeatureModel transformInner(final de.vill.model.FeatureModel model, final String modelName, final STRATEGY strategy)
			throws NotSupportedVariabilityTypeException {
		return UvlToFeatureIde.transform(model, strategy == STRATEGY.ROUNDTRIP);
	}

	@Override
	public de.vill.model.FeatureModel transformInner(final FeatureModel model, final String modelName, final STRATEGY strategy)
			throws NotSupportedVariabilityTypeException {
		return FeatureIdeToUvl.transform(model, strategy == STRATEGY.ROUNDTRIP);
	}

	@Override
	public IStatistics<FeatureModel> getTargetStatistics() {
		return FeatureIdeStatistics.getInstance();
	}
	
}
