# FeatureIDE plugin for TraVarT

[![DOI](https://zenodo.org/badge/1011201096.svg)](https://doi.org/10.5281/zenodo.18508064)

This repository contains a wrapper of the FeatureIDE library to the TraVarT Ecosystem.

## FeatureIDE library
The plugin uses the [FeatureIDE library](https://featureide.github.io/) (`lib.fm`, version 3.12.0) to read and write FeatureIDE files. It is not on Maven Central, so the jar of the [release](https://github.com/FeatureIDE/FeatureIDE/releases/tag/v3.12.0) is stored in `lib/`, and `pom.xml` declares this folder as a Maven repository. FeatureIDE is licensed under the LGPL 3.0.

For an update, add a folder with the new version below `lib/de/ovgu/featureide/lib.fm`, change the version in `pom.xml`, and delete the old folder.
