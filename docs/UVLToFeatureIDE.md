# Transformation from UVL to FeatureIDE

FeatureIDE has Boolean features and propositional constraints. It has no counterpart for several groups below one feature, cardinalities, numbers, texts and attributes. The FeatureIDE model has the same configurations as the UVL model, except for the constraints that are left out (see [Not working](#not-working)). ONEWAY and ROUNDTRIP use the same rules.

The rules for the transformation are the following:

## Features

> ## Rule 1.1: Feature
> Every feature becomes a feature with the same name. The root stays the root. The attributes `abstract true` and `hidden true` become `abstract="true"` and `hidden="true"`. The attribute `description` becomes the description of the feature, with a line break for `\n`.

> ## Rule 1.2: Mandatory and Optional Group
> The features of all mandatory and optional groups of a feature are written below one `and`. The features of a mandatory group get `mandatory="true"`.

> ## Rule 1.3: Or and Alternative Group
> When a feature only has one group and it is an or group, the feature becomes an `or`. For an alternative group, it becomes an `alt`.\
> When there is only one feature in the group, it becomes mandatory, because the group needs one feature.

> ## Rule 1.4: Several Groups
> FeatureIDE allows only one kind of group below a feature. When a feature $f$ has several groups, it becomes an `and`. For each of its or and alternative groups, a helper is created below $f$: an abstract and mandatory feature with this group. Mandatory and optional groups never need a helper.\
> A helper is always selected together with $f$, so it does not change the number of configurations. Its name is `f_OR_0` or `f_ALTERNATIVE_0`, as in the UVL reader of FeatureIDE. If a feature already has this name, the number is increased.\
> E.g., the feature model:
> ```uvl
> features
>     Car
>         alternative
>             Gas
>             Electric
>         optional
>             Radio
> ```
> is transformed to:
> ```xml
> <and mandatory="true" name="Car">
>     <alt abstract="true" mandatory="true" name="Car_ALTERNATIVE_0">
>         <feature name="Gas"/>
>         <feature name="Electric"/>
>     </alt>
>     <feature name="Radio"/>
> </and>
> ```

> ## Rule 1.5: Cardinality of a Group
> Let $[l..u]$ be the cardinality of a group with $n$ features below $f$. Some cardinalities have the same meaning as another group, and are treated like it:
>
> |Cardinality|Group|
> |  -------  |  -------  |
> |$[1..1]$|alternative|
> |$[1..n]$, `[1..*]`|or|
> |$[0..n]$, `[0..*]`|optional|
> |$[n..n]$|mandatory|
>
> For all others, the features are optional, and constraints ensure the bounds:
> - **Lower bound:** at least one of every $n-l+1$ features is selected when $f$ is selected
> - **Upper bound:** no $u+1$ features are selected together. For $u=1$, this is one constraint `<atmost1>` with all features
>
> E.g., the feature model:
> ```uvl
> features
>     Car
>         [1..2]
>             A
>             B
>             C
> ```
> gets the constraints $Car => A | B | C$ and $!(A \& B \& C)$.\
> When a bound needs more than 4,000 constraints, it is left out with a warning, e.g., for at most 15 of 30 features.

## Constraints

> ## Rule 2.1: Constraint
> |UVL|FeatureIDE|
> |  -------  |  -------  |
> |`A`|`<var>A</var>`|
> |`!A`|`<not>`|
> |`A & B & C`|`<conj>` with all parts|
> |`A \| B \| C`|`<disj>` with all parts|
> |`A => B`|`<imp>`|
> |`A <=> B`|`<eq>`|
>
> It makes no difference if the constraint is in the section `constraints` or an attribute of a feature, e.g., `A {constraint B => C}`.

## Not working
Lost with a warning in the log, some wrong configurations are possible then:
- Constraints with numbers, texts, functions or attributes, e.g., `A => N > 3`, `B => sum(cost) < 6` or `A.active => B`. The whole constraint is left out
- The bounds of very large groups with a cardinality (rule 1.5)

Lost without a message:
- All attributes except for `abstract`, `hidden` and `description`
- The types Integer, Real and String. Such a feature becomes a normal feature
- The cardinality of a feature, e.g., `A cardinality [1..3]`

Other known problems:
- The helper features stay in the model when it is transformed back to UVL. The configurations are the same
