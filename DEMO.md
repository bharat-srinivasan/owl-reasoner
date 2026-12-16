# Can everyone eat this menu?

## RDF, OWL, and reasoners: a working Java proof of concept

This walkthrough evaluates whether dishes meet guests' dietary requirements, explains the supporting evidence, and explores substitutions and uncertainty. It combines a short technical presentation with executable demonstrations and discussion over **120 minutes**.

The central separation is:

> RDF represents source facts. OWL defines their logical meaning. HermiT derives consequences. Application code evaluates completeness, disagreements, and dietary requirements.

## Session outline

| Time | Topic |
| --- | --- |
| 0–10 min | Problem, guests, and source data |
| 10–25 min | RDF/OWL model, architecture, and implementation choices |
| 25–40 min | Original menu, nested recipe, and inference evidence |
| 40–60 min | Incomplete declarations, conflicting sources, and catalog claims |
| 60–80 min | Substitutions and independent requirements |
| 80–95 min | OWL profiles, engine alternatives, and recommendation |
| 95–120 min | Live input changes, questions, and next steps |

Questions and code inspection are included in these time allocations.

## Running the walkthrough

Use JDK 21 or newer, Maven, and Make. Run commands from the project root. Dependencies are downloaded on the first build; the default Maven configuration uses a project-local cache.

```sh
make verify
```

This runs the tests and generates the original-menu and substitution outputs. A successful run is required before using the saved-report commands below.

| Command | Behavior |
| --- | --- |
| `make demo` | Load input, run reasoning, assess requirements, and regenerate reports |
| `make explain` | Read and display a saved guest/recipe assessment |
| `make query` | Execute a SPARQL SELECT query over saved RDF exports |
| `make test` | Run reasoning, policy, validation, and CLI tests |

`explain` and `query` do not rerun HermiT. After editing data or ontology definitions, run `demo` again into the intended output directory. More build details are in [README.md](README.md).

## 1. Problem and input

| Guest | Requirements |
| --- | --- |
| Mira | Vegan: excludes Animal and its subcategories |
| Leo | Dairy-free: excludes Dairy and its subcategories |
| Sam | Vegan and nut-free: also excludes Nut and its subcategories |

| Dish | Direct components |
| --- | --- |
| Pesto pasta | Wheat, basil pesto, salt |
| Creamy bowl | Rice, chickpea, oat cream |
| Party salad | Pesto pasta, tomato, simple dressing |
| Chickpea stew | Chickpea, tomato, house sauce |

Open [the input JSON](data/menu_data.json). Its arrays are relational-style tables with case-sensitive IDs. Recipes can reference ingredients, products, or other recipes. Declarations retain their source and completeness status. No source priority is supplied.

Three data cases drive the demonstration:

- D01 lists Parmesan in basil pesto, although catalog A labels the product vegan.
- D04 lists tomato and olive oil in house sauce, but marks the declaration partial.
- D06 and D07 both claim complete tomato-sauce lists; only D07 lists cow milk.

A complete recipe lists all direct components. It does not make a nested product declaration complete. [DATA.md](DATA.md) explains the input relationships in more detail.

## 2. Model, architecture, and design choices

### RDF facts and OWL definitions

RDF expresses subject–predicate–object statements. Turtle (`.ttl`) is the readable serialization used for our exported RDF. OWL provides formal class/property semantics and can itself be expressed in Turtle, as in [food-ontology.owl](ontology/food-ontology.owl).

These are source facts after mapping the JSON:

```turtle
@prefix ingredient: <https://example.org/menu/ingredients/> .
@prefix cat: <https://example.org/menu/category/> .
@prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .

ingredient:parmesan a cat:cheese .
cat:cheese rdfs:subClassOf cat:dairy .
cat:dairy rdfs:subClassOf cat:animal .
```

Category relationships come from the JSON hierarchy. The ontology file supplies definitions such as:

```text
DairyContainingDish ≡ Recipe AND (hasAcceptedIngredient SOME Dairy)
```

`SOME` means at least one accepted ingredient belongs to Dairy. Equivalence works in both directions; it is more than a one-way instruction. It does not establish list completeness.

### Execution flow

```mermaid
flowchart TD
    CLI[OwlReasoner and command handlers] --> DEMO[DemoService]
    DEMO --> DATA[Validate JSON and map asserted RDF]
    DATA --> SCENARIO[ScenarioRunner: original or substitution]
    SCENARIO --> EVIDENCE[Java: accepted ingredient links]
    ONTOLOGY[OWL ontology] --> HERMIT[OWL API and HermiT]
    DATA --> HERMIT
    EVIDENCE --> HERMIT
    HERMIT -->|Live category entailments| DECISIONS[Java dietary assessment]
    SCENARIO -->|Declarations and completeness| DECISIONS
    HERMIT --> INFERRED[Selected inferred types]
    DECISIONS --> REPORTS[JSON decisions and console explanations]
    INFERRED --> EXPORT[Separate RDF exports and SPARQL results]
```

| Responsibility | Owner |
| --- | --- |
| Parse and validate records; map them to RDF | Application Java |
| Traverse nested recipes and reconcile accepted ingredient links | Application Java |
| Infer category memberships and OWL dish classifications | HermiT |
| Check logical consistency | HermiT |
| Interpret completeness and competing declarations | Application Java |
| Apply each requirement and combine guest outcomes | Application Java, using HermiT entailment queries |
| Persist reports and query saved RDF | Application Java and Jena |

The CLI uses the Command pattern with constructor injection. `OwlReasoner` wires dependencies; scenario execution, persistence, and terminal formatting have separate responsibilities. See [OVERVIEW.md](OVERVIEW.md) for package-level architecture and command flows.

### Why this implementation?

| Choice | Reason |
| --- | --- |
| Java and OWL API | Direct integration with HermiT and an inspectable Java codebase |
| HermiT | Genuine OWL entailment and consistency checks; the application validates OWL 2 DL conformance |
| Jena ARQ | RDF construction/serialization and executable SPARQL queries |
| Separate asserted, accepted, and inferred graphs | Keep source facts, application-derived premises, and logical consequences distinguishable |
| Fresh reasoner per scenario | Keep substitutions isolated and avoid assuming general incremental reasoning support |
| Files and in-memory processing | Sufficient for a small, single-process POC without a database |

OWL API is an ontology interface, not the reasoning engine. Jena is used here for RDF/SPARQL, not as a complete OWL 2 DL reasoner.

## 3. Original menu and an observable inference

```sh
make demo
make explain RECIPE=party-salad GUEST=mira
```

Expected original-menu results:

| Dish | Mira | Leo | Sam |
| --- | --- | --- | --- |
| Pesto pasta | Unsuitable | Unsuitable | Unsuitable |
| Creamy bowl | Suitable | Suitable | Suitable |
| Party salad | Unsuitable | Unsuitable | Unsuitable |
| Chickpea stew | Unknown | Unknown | Unknown |

Follow the party-salad explanation:

```text
Java follows source evidence:
Party salad → Pesto pasta → Basil pesto → D01 / maker-sheet → Parmesan

Java creates an accepted link:
Party salad hasAcceptedIngredient Parmesan

HermiT derives:
Parmesan belongs to Dairy and Animal
Party salad is a DairyContainingDish and AnimalDerivedContainingDish

Java assesses:
Mira's vegan requirement excludes Animal → UNSUITABLE
```

Inspect these artifacts in the editor:

| Artifact | What to locate |
| --- | --- |
| `output/asserted.ttl` | Parmesan's Cheese type, category subclass relationships, and D01 evidence |
| `output/accepted-evidence.ttl` | Party salad's accepted ingredient link and supporting path |
| `output/inferred.ttl` | Parmesan's inherited categories and party salad's containing-dish types |
| `ontology/food-ontology.owl` | The existential dish definitions that support classification |

The decision engine asks the live reasoner about ingredient categories. It does not read `inferred.ttl` or merely map inferred dish-class names to final outcomes.

### How the result is checked

```sh
make test
```

In `MenuReasonerTest`, inspect `hermitDerivesUnassertedCategoryAndDishTypes`: a relevant type is absent from the assertions, then HermiT is asked whether it is entailed. Other tests exercise deliberate inconsistency, source uncertainty, substitutions, and CLI export/query behavior.

A negative dairy-containing entailment test is not proof of dairy-free suitability. Tests establish the exercised cases; they are not a formal certification of the entire reasoning engine.

### Decision and explanation format

Open `output/decisions.json`. Each decision includes:

```text
scenario, recipe, guest, outcome
requirements
    requirement ID
        outcome
        evidence
        caveats
```

Evidence distinguishes source assertions, HermiT-derived memberships, and policy statements. Caveats identify incomplete lists, source differences, and catalog claims. These readable traces are built by the application; they are not minimal formal proofs from HermiT.

## 4. Incomplete and conflicting evidence

### Partial house-sauce declaration

```sh
make explain RECIPE=chickpea-stew GUEST=mira
```

Expected: **Unknown**. D04 lists tomato and olive oil but is partial. The complete chickpea-stew recipe does not resolve that nested uncertainty.

OWL uses open-world semantics: missing statements do not establish their negation. Positive suitability in this POC additionally depends on complete relevant ingredient paths and the dataset's stated coverage of dietary categories. It is an application conclusion under those assumptions. See the [W3C OWL primer](https://www.w3.org/TR/owl2-primer/).

**Discussion:** If D04 listed a known excluded ingredient while remaining partial, that ingredient could still establish unsuitability. Incompleteness does not erase positive evidence.

### Tomato-sauce source disagreement

```sh
make query
make explain RECIPE=chickpea-stew GUEST=leo SCENARIO_DIR=output/scenarios/S04
```

S04 replaces house sauce with tomato sauce. The query shows both source declarations:

| Declaration | Source | Status | Listed ingredients |
| --- | --- | --- | --- |
| D06 | maker-sheet | Complete | Tomato, olive oil |
| D07 | supplier-sheet | Complete | Tomato, olive oil, cow milk |

Inspect `output/products.json` for the product assessments:

| Requirement | D06 assessment | D07 assessment | Combined product assessment |
| --- | --- | --- | --- |
| Vegan | Suitable | Unsuitable | Unknown |
| Dairy-free | Suitable | Unsuitable | Unknown |
| Nut-free | Suitable | Suitable | Suitable |

The policy evaluates each declaration independently and returns a common outcome when all agree; otherwise it returns Unknown. Missing declarations also yield Unknown. For a guest, any Unsuitable requirement wins; otherwise any Unknown wins; otherwise the guest result is Suitable.

For OWL dish-classification premises, Java accepts only ingredients appearing in every available declaration. This intersection serves a different purpose from the requirement-specific declaration assessments. Two declarations can each establish unsuitability through different ingredients even if their intersection contains neither ingredient.

This source disagreement is not automatically OWL inconsistency: a `complete` source flag is not an OWL assertion that every omitted ingredient is absent.

### Catalog claim versus ingredient evidence

Return to the original party-salad explanation and locate the catalog A vegan claim for basil pesto. It remains visible with its source but cannot override D01's declared Parmesan.

## 5. Substitutions: benefit and tradeoff

```sh
make explain RECIPE=pesto-pasta GUEST=sam SCENARIO_DIR=output/scenarios/S01
```

S01 replaces basil pesto with cashew pesto:

| Requirement | Original pesto pasta | With S01 |
| --- | --- | --- |
| Vegan | Unsuitable | Suitable |
| Nut-free | Suitable | Unsuitable |
| Sam's overall result | Unsuitable | Unsuitable |

D02 lists cashew. Its Nut membership is directly asserted and verified by HermiT; that specific membership is not a new inferred fact. Each requirement must be assessed independently.

Additional comparisons:

```sh
make explain RECIPE=party-salad GUEST=sam SCENARIO_DIR=output/scenarios/S02
make explain RECIPE=chickpea-stew GUEST=mira SCENARIO_DIR=output/scenarios/S03
```

- S02 uses simple dressing: party salad becomes suitable for Sam, including through its nested pesto pasta.
- S03 replaces partial house sauce with complete simple dressing: chickpea stew becomes suitable under the policy.
- S04 introduces conflicting tomato-sauce evidence: vegan/dairy-free outcomes remain unknown.

Scenarios are independent. Original source RDF is preserved in each scenario; accepted ingredient links describe the hypothetical replacement. `scenario.json` identifies that replacement.

### Exploring RDF with a custom query

The query command accepts a custom `.rq` file containing SPARQL SELECT. For example:

```sh
mkdir -p output/demo-queries
cat > output/demo-queries/dairy-dishes.rq <<'SPARQL'
PREFIX food: <https://example.org/menu/vocab/>
SELECT DISTINCT ?dish
WHERE { ?dish a food:DairyContainingDish . }
ORDER BY ?dish
SPARQL

make query QUERY=output/demo-queries/dairy-dishes.rq
make query QUERY=output/demo-queries/dairy-dishes.rq SCENARIO_DIR=output/scenarios/S01
```

Expected: the original graph returns party salad and pesto pasta; S01 returns no dairy-containing dishes. The second result is absence of positive dairy-containing entailments, not proof of dairy-free suitability.

The CLI queries the union of saved asserted, accepted, and inferred RDF. During demo export, `inferred-categories.txt` is produced from inferred facts alone. Final suitability assessments are currently stored in JSON, not RDF; a SPARQL query for missing Animal types is therefore not a substitute for the decision policy. Natural-language prompts are not implemented.

## 6. OWL profiles, alternatives, and recommendation

| Scope | Useful workload | Engine example | Selection consideration |
| --- | --- | --- | --- |
| OWL 2 EL | Large taxonomies and existential class relationships | ELK | Check its supported fragment and required reasoning tasks |
| OWL 2 RL | Rule-oriented reasoning and materialized facts | RDFox's OWL-to-rules support | Review supported constructs and translation warnings |
| OWL 2 DL | Richer description-logic expressions under global restrictions | HermiT | Greater expressivity can increase computational cost |

EL and RL restrict OWL syntax for particular computational benefits. They are not file formats or selectable HermiT modes. DL is the broader description-logic setting. QL, another profile, focuses on relational query rewriting and is outside this implementation. See the [W3C profile specification](https://www.w3.org/TR/owl2-profiles/).

[ELK](https://github.com/liveontologies/elk-reasoner) implements a fragment of OWL 2 EL. [RDFox](https://docs.oxfordsemantic.tech/reasoning.html#owl-2-support-in-rdfox) documents OWL translation into rules, including unsupported constructs. [HermiT](https://www.hermit-reasoner.com/) uses hypertableau reasoning for OWL.

HermiT provides a working Java/OWL API integration with profile, consistency, and entailment checks. This model does not demonstrate that full DL expressivity is necessary. EL is a candidate for evaluation. An RL implementation would require checking the semantics of the bidirectional existential definitions; replacing them with one-way rules is a deliberate modeling change.

Ordinary Java traversal or SPARQL property paths can reproduce this simple category ancestry. OWL adds reusable formal definitions and consistency/classification semantics; it does not solve source trust or missing data.

**Recommendation:** for a fixed, small menu, ordinary application code is simpler. Consider OWL where shared taxonomies, reusable domain definitions, interoperability, and formal reasoning justify the additional modeling and integration effort. Compare actual workloads before claiming a performance or cost advantage.

## 7. Live input changes

This exercise changes copied data, preserving `data/menu_data.json`. It can be performed by editing copies in an editor, or with this optional Python helper:

```sh
python3 - <<'PY'
import copy
import json
from pathlib import Path

original = json.loads(Path('data/menu_data.json').read_text())
directory = Path('output/workshop/inputs')
directory.mkdir(parents=True, exist_ok=True)

complete = copy.deepcopy(original)
next(d for d in complete['product_declarations']
     if d['id'] == 'D04')['list_status'] = 'complete'
(directory / 'complete.json').write_text(json.dumps(complete, indent=2) + '\n')

with_milk = copy.deepcopy(complete)
with_milk['product_declaration_items'].append({
    'declaration_id': 'D04', 'ingredient_id': 'cow_milk'
})
(directory / 'with-milk.json').write_text(json.dumps(with_milk, indent=2) + '\n')
PY
```

Before running, predict the effect on each guest. Then execute:

```sh
make demo INPUT=output/workshop/inputs/complete.json OUTPUT=output/workshop/complete
make explain RECIPE=chickpea-stew GUEST=sam SCENARIO_DIR=output/workshop/complete

make demo INPUT=output/workshop/inputs/with-milk.json OUTPUT=output/workshop/with-milk
make explain RECIPE=chickpea-stew GUEST=sam SCENARIO_DIR=output/workshop/with-milk
```

| Chickpea-stew variant | Mira | Leo | Sam |
| --- | --- | --- | --- |
| Original partial D04 | Unknown | Unknown | Unknown |
| D04 marked complete | Suitable | Suitable | Suitable |
| Complete D04 with cow milk | Unsuitable | Unsuitable | Unsuitable |

Each demo run also produces substitution results. Inspect the original-menu report in the selected directory; the final printed substitution table is not the original-menu table.

**Discussion:** What evidence would be required if ingredient classifications themselves became incomplete? How should a future source-priority policy affect conflicting declarations? Which parts of the system would change?

## Findings, limits, and next steps

The POC demonstrates real OWL entailment, source-aware explanations, nested recipes, independent dietary requirements, partial/conflicting evidence, and isolated substitutions. Tests cover expected consequences, non-entailments, intentional inconsistency, decision policies, validation, and CLI behavior.

The result is relative to its premises and policy. Source flags and category coverage are accepted assumptions; there is no source ranking, formal proof export, scale benchmark, or general incremental-reasoning implementation. Explanations are readable evidence traces. JSON parsing is localized, but Jackson rows still appear downstream, so ingestion is not yet fully source-independent.

A practical next step is typed domain records with a `MenuSource` interface and shared validation, alongside explicit classification-completeness handling. Persistence, alternative reasoners, and performance optimizations should follow concrete requirements and measurements.

Supporting material: [README](README.md) for execution, [OVERVIEW](OVERVIEW.md) for architecture, and [DATA](DATA.md) for input relationships.
