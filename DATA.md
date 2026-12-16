# Understanding menu_data.json

The supplied [menu_data.json](data/menu_data.json) describes a dinner-planning problem: guests have dietary requirements, recipes contain ingredients or packaged products, and different sources provide ingredient information.

It is structured like a small relational database. Each business array is a table, each object is a row, and IDs connect records. It contains business facts and source claims, not RDF triples, OWL axioms, or calculated suitability results.

## Top-level structure

| Section | Records | Purpose |
| --- | ---: | --- |
| `sources` | 6 | Identifies where classifications, recipes, declarations, and catalog claims come from |
| `food_categories` | 13 | Defines the category hierarchy |
| `ingredients` | 13 | Assigns individual ingredients to categories |
| `dietary_requirements` | 3 | Defines requirements and excluded category roots |
| `guests` | 3 | Identifies dinner guests |
| `guest_requirements` | 4 | Links guests to one or more dietary requirements |
| `products` | 6 | Identifies packaged products |
| `product_declarations` | 7 | Records source-specific product ingredient declarations and completeness |
| `product_declaration_items` | 20 | Links declarations to their listed ingredients |
| `recipes` | 4 | Describes dishes, their sources, and completeness |
| `recipe_components` | 12 | Links recipes to ingredients, products, or nested recipes |
| `catalog_listings` | 9 | Records grocery catalog entries for products |
| `catalog_labels` | 3 | Records dietary claims attached to catalog listings |
| `substitutions` | 4 | Lists candidate product replacements |

The file also includes `schema`, `description`, and `notes`. These explain the dataset's conventions and assumptions. The schema identifier is `menu-relational-starter-1.0`.

## IDs and relationships

IDs are case-sensitive. Fields ending in `_id` reference other records. For example:

```json
{"guest_id": "sam", "requirement_id": "nut_free"}
```

This connects guest `sam` to dietary requirement `nut_free`.

Recipe components use both a table name and an ID:

```json
{
  "recipe_id": "party-salad",
  "component_type": "recipes",
  "component_id": "pesto-pasta"
}
```

Here, `component_type` says to look in the `recipes` table. Other allowed component types are `ingredients` and `products`. Display names are labels; IDs establish identity.

## Guests and dietary requirements

| Guest | Requirements |
| --- | --- |
| Mira (`mira`) | Vegan |
| Leo (`leo`) | Dairy-free |
| Sam (`sam`) | Vegan and nut-free |

`guests` stores identities. `dietary_requirements` defines exclusions. `guest_requirements` supplies the links, allowing a guest to have several requirements.

| Requirement ID | Excluded category |
| --- | --- |
| `vegan` | `animal` and its descendants |
| `dairy_free` | `dairy` and its descendants |
| `nut_free` | `nut` and its descendants |

Each requirement matters independently. Meeting Sam's vegan requirement alone does not establish that he can eat a dish.

## Categories and ingredients

`food_categories` defines parent relationships:

```text
Ingredient
├── Plant
│   ├── Nut
│   ├── Grain
│   ├── Legume
│   ├── Herb
│   ├── Vegetable
│   └── Plant oil
├── Animal
│   └── Dairy
│       └── Cheese
├── Neutral
└── Fungal
```

`ingredients` assigns each ingredient to a category:

| Ingredient | Assigned category |
| --- | --- |
| Water, salt | Neutral |
| Basil | Herb |
| Olive oil | Plant oil |
| Tomato | Vegetable |
| Wheat, oat, rice | Grain |
| Chickpea | Legume |
| Parmesan | Cheese |
| Cow milk | Dairy |
| Cashew | Nut |
| Nutritional yeast | Fungal |

For example, the input says:

```json
{"id": "parmesan", "name": "Parmesan", "category_id": "cheese"}
```

It also records Cheese's parent as Dairy and Dairy's parent as Animal. Our application represents these relationships in OWL, allowing HermiT to derive Parmesan's Dairy and Animal memberships.

The input notes explicitly say that its hierarchy and ingredient assignments cover the dietary categories relevant to this sample. Our suitability policy relies on that coverage; it must not be assumed for arbitrary incomplete datasets.

## Recipes and direct components

| Recipe | Direct components |
| --- | --- |
| Pesto pasta (`pesto-pasta`) | Wheat, basil pesto, salt |
| Creamy bowl (`creamy-bowl`) | Rice, chickpea, oat cream |
| Party salad (`party-salad`) | Pesto pasta, tomato, simple dressing |
| Chickpea stew (`chickpea-stew`) | Chickpea, tomato, house sauce |

All four recipes come from `recipe-card` and have `list_status: complete`.

Complete means all **direct** components are listed. It does not establish completeness of a nested product's declaration. Chickpea stew has a complete recipe list but contains house sauce, whose declaration is partial.

Party salad demonstrates nesting:

```text
Party salad
└── Pesto pasta
    └── Basil pesto
        └── Declaration D01
            └── Parmesan
```

This path combines relationships from three tables: `recipe_components`, `product_declarations`, and `product_declaration_items`.

## Products, declarations, and ingredient lists

`products` identifies six packaged products. Their ingredient information is stored separately so multiple sources can describe the same product without overwriting one another.

- `product_declarations` supplies the declaration ID, product ID, source ID, and completeness status.
- `product_declaration_items` supplies the ingredients listed by each declaration.

| Declaration | Product | Source ID | Status | Listed ingredients |
| --- | --- | --- | --- | --- |
| D01 | Basil pesto | `maker-sheet` | Complete | Basil, olive oil, Parmesan |
| D02 | Cashew pesto | `maker-sheet` | Complete | Basil, olive oil, cashew, nutritional yeast |
| D03 | Oat cream | `maker-sheet` | Complete | Oat, water, olive oil |
| D04 | House sauce | `maker-sheet` | **Partial** | Tomato, olive oil |
| D05 | Simple dressing | `maker-sheet` | Complete | Olive oil, water, salt |
| D06 | Tomato sauce | `maker-sheet` | Complete | Tomato, olive oil |
| D07 | Tomato sauce | `supplier-sheet` | Complete | Tomato, olive oil, **cow milk** |

### Partial information: house sauce

D04 lists tomato and olive oil, but its status is partial. These ingredients are present according to the declaration; additional ingredients may be missing. The absence of a listed animal or nut ingredient cannot establish suitability.

### Conflicting information: tomato sauce

D06 and D07 both claim complete lists, but only D07 lists cow milk. The input supplies no source priority. Both declarations must be preserved.

In the implemented application policy, vegan and dairy-free outcomes are unknown because the declarations disagree on those requirements. Nut-free is suitable under the sample's completeness and classification assumptions because both declarations support that requirement. These outcomes are application results, not fields in the source JSON.

## Sources and provenance

| Source ID | Meaning |
| --- | --- |
| `glossary` | Synthetic category hierarchy and ingredient classifications |
| `recipe-card` | Synthetic recipe descriptions |
| `maker-sheet` | Product maker ingredient declarations |
| `supplier-sheet` | Product supplier ingredient declarations |
| `shop-a` | Grocery catalog A |
| `shop-b` | Grocery catalog B |

Recipes, product declarations, and catalog listings explicitly reference sources. The glossary source describes the category reference data; individual category and ingredient rows do not themselves contain `source_id` fields.

Source identity enables explanations such as “D07 from supplier-sheet lists cow milk.” It does not imply that the supplier is more or less authoritative than the maker.

## Catalog listings and dietary claims

`catalog_listings` records catalog-specific names and links them to product IDs. For example, catalog A lists `basil-pesto` as “Basil pesto,” while catalog B calls the same product “Green herb sauce.” These are two listings of one identified product.

`catalog_labels` records three claims:

| Listing | Product | Catalog claim |
| --- | --- | --- |
| A01 | Basil pesto | Vegan |
| A02 | Cashew pesto | Vegan |
| A03 | Oat cream | Dairy-free |

All three labels belong to catalog A listings. The basil-pesto vegan claim conflicts with D01's declared Parmesan. A catalog label is a source claim, not a verified dietary conclusion. The absence of a catalog label is also not a negative dietary claim.

## Candidate substitutions

| ID | Original product | Replacement product |
| --- | --- | --- |
| S01 | Basil pesto | Cashew pesto |
| S02 | Basil pesto | Simple dressing |
| S03 | House sauce | Simple dressing |
| S04 | House sauce | Tomato sauce |

The input says the host is willing to consider these replacements. It does not say they satisfy every guest's requirements or are reversible relationships.

S01 illustrates the tradeoff: replacing Parmesan-containing basil pesto with cashew pesto can satisfy vegan requirements while introducing a nut-free failure. S03 offers a complete declaration in place of partial house-sauce information. S04 introduces conflicting tomato-sauce evidence.

Our demo evaluates each substitution independently, including occurrences inside nested recipes. This scenario behavior belongs to the application; it is not an additional fact asserted by the input.

## How the project uses this data

```text
JSON records
    → validated source records
    → asserted RDF triples
    → evidence resolution and accepted ingredient links
    → OWL ontology + HermiT entailments
    → Suitable / Unsuitable / Unknown decisions with explanations
```

The input does not contain final decisions. Java preserves declarations, follows nested paths, and applies completeness/conflict policies. HermiT derives logical category and dish memberships from the OWL model. The application combines both to assess each guest.

See [README.md](README.md) for the exact implemented policy and commands, [OVERVIEW.md](OVERVIEW.md) for architecture, and [DEMO.md](DEMO.md) for the demo walkthrough.
