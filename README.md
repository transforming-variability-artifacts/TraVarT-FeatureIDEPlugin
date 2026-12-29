# FeatureIDE plugin for TraVarT

[![DOI](https://zenodo.org/badge/1011201096.svg)](https://doi.org/10.5281/zenodo.18508064)

This plugin adds FeatureIDE models to the TraVarT ecosystem.

## Transformations
1. FeatureIDE to UVL: the rules are described in [docs/FeatureIDEToUVL.md](docs/FeatureIDEToUVL.md). The UVL model has the same configurations as the FeatureIDE model.
2. UVL to FeatureIDE: this direction still uses the UVL reader of the FeatureIDE library, which was made for an older UVL library. Only the first and the last part of a constraint such as `A | B | C` are kept, group cardinalities such as `[1..2]` get wrong constraints, and attributes other than `abstract`, and the types of features, are lost.

The tests compare all configurations of small models before and after the transformation.

## FeatureIDE library
The plugin uses the [FeatureIDE library](https://featureide.github.io/) (`lib.fm`, version 3.12.0) to read and write FeatureIDE files. It is not on Maven Central, so the jar of the [release](https://github.com/FeatureIDE/FeatureIDE/releases/tag/v3.12.0) is stored in `lib/`, and `pom.xml` declares this folder as a Maven repository. FeatureIDE is licensed under the LGPL 3.0.

For an update, add a folder with the new version below `lib/de/ovgu/featureide/lib.fm`, change the version in `pom.xml`, and delete the old folder.
