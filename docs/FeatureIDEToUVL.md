# Transformation from FeatureIDE to UVL

Both languages describe a tree of features with constraints, so almost every element has a counterpart. The UVL model always has the same configurations as the FeatureIDE model. ONEWAY and ROUNDTRIP use the same rules.

The rules for the transformation are the following:

## Features

> ## Rule 1.1: Feature
> Every feature becomes a feature with the same name. The root stays the root.

> ## Rule 1.2: `and`
> The features below an `and` become a mandatory group (all features with `mandatory="true"`) and an optional group (all others).\
> The order of the features in each group stays the same.

> ## Rule 1.3: `or` and `alt`
> The features below an `or` become an or group, the features below an `alt` become an alternative group. The attribute `mandatory` of these features has no meaning in FeatureIDE and is left out.\
> When there is only one feature in the group, it becomes mandatory, because the group needs one feature.

> ## Rule 1.4: Abstract and Hidden Features
> `abstract="true"` and `hidden="true"` become the attributes `abstract` and `hidden`.\
> E.g., the FeatureIDE model:
> ```xml
> <and abstract="true" mandatory="true" name="Car">
>     <feature name="Radio"/>
>     <alt mandatory="true" name="Engine">
>         <feature name="Gas"/>
>         <feature name="Electric"/>
>     </alt>
> </and>
> ```
> is transformed to:
> ```uvl
> features
>     Car {abstract true}
>         mandatory
>             Engine
>                 alternative
>                     Gas
>                     Electric
>         optional
>             Radio
> ```

> ## Rule 1.5: Names
> The characters `.` and `"` and line breaks are not allowed in UVL names. They are replaced by `_`, and a warning is logged. If another feature already has this name, `_2`, `_3` etc. is added. A valid name never changes.

> ## Rule 1.6: Description
> The description of a feature becomes the attribute `description`. UVL texts cannot contain a single quote or a line break yet. `'` is replaced by `’`, and a line break is written as `\n`.\
> E.g., `<description>Only for city cars</description>` becomes `description 'Only for city cars'`.

## Constraints

> ## Rule 2.1: Not, Implication and Equivalence
> |FeatureIDE|UVL|
> |  -------  |  -------  |
> |`<var>A</var>`|`A`|
> |`<not>`|`!A`|
> |`<imp>`|`A => B`|
> |`<eq>`|`A <=> B`|

> ## Rule 2.2: And, Or
> `<conj>` and `<disj>` with any number of parts become one constraint with `&` or `|`, e.g., `A | B | C`.

> ## Rule 2.3: At Most One
> UVL has no counterpart for `<atmost1>`. No two of its parts can be true at the same time, so `<atmost1>` with $A$, $B$ and $C$ becomes $!(A \& B) \& !(A \& C) \& !(B \& C)$.

## Not working
Lost with a warning in the log:
- Descriptions of constraints

Lost without a message:
- Comments, tags, properties, and the layout of the diagram

Stops with an error:
- A constraint with a feature that does not exist

Other known problems:
- A feature with a name such as `Type` or `Real` is transformed correctly, but the UVL library writes these names without quotes and cannot read the file again
