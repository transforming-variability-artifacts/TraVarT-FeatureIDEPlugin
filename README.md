# FeatureIDE plugin for TraVarT

[![DOI](https://zenodo.org/badge/1011201096.svg)](https://doi.org/10.5281/zenodo.18508064)

This plugin adds FeatureIDE models to the TraVarT ecosystem.

## Transformations
1. FeatureIDE to UVL: the rules are described in [docs/FeatureIDEToUVL.md](docs/FeatureIDEToUVL.md). The UVL model has the same configurations as the FeatureIDE model.
2. UVL to FeatureIDE: the rules are described in [docs/UVLToFeatureIDE.md](docs/UVLToFeatureIDE.md). The FeatureIDE model has the same configurations as the UVL model, except for constraints that FeatureIDE cannot express, e.g., with numbers. They are left out with a warning. FeatureIDE allows only one kind of group below a feature, so abstract helper features are added where they are needed.

ONEWAY and ROUNDTRIP use the same rules.

The tests compare all configurations of small models before and after the transformation.

## FeatureIDE library
The plugin uses the [FeatureIDE library](https://featureide.github.io/) (`lib.fm`, version 3.12.0) to read and write FeatureIDE files. It is not on Maven Central, so the jar of the [release](https://github.com/FeatureIDE/FeatureIDE/releases/tag/v3.12.0) is stored in `lib/`, and `pom.xml` declares this folder as a Maven repository. FeatureIDE is licensed under the LGPL 3.0.

For an update, add a folder with the new version below `lib/de/ovgu/featureide/lib.fm`, change the version in `pom.xml`, and delete the old folder.
