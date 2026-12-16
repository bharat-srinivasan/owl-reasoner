# Menu Dietary Reasoner POC — Implementation Overview

**Status:** Implemented and verified. The CLI, RDF exports, HermiT integration, SPARQL examples, and 16 automated tests are working. See [README.md](README.md) for verified commands and the exact evidence policy, and [DEMO.md](DEMO.md) for the presentation walkthrough.

This document retains the design rationale. `OwlReasoner` wires the application. CLI dispatch uses the Command pattern; scenario execution, report persistence, and console formatting have separate classes. Ontology loading and inference export remain in `HermitReasonerService`.

The application is a single Java CLI that answers “Which dishes can each guest eat?” using the supplied menu data, RDF, an OWL ontology, and genuine HermiT reasoning. Source assertions, accepted evidence, reasoner entailments, and application decisions remain distinguishable. See [DATA.md](DATA.md) for the input tables and their relationships.

## Inputs and scope

- `menu_data.json`: categories, ingredients, recipes, products, source declarations, guests, dietary requirements, catalog claims, and substitutions.
- `Hiring - OWL Reasoners - Candidate Brief.pdf`: original assignment; extracted and reviewed before implementation.

The initial deliverable is a modular monolith with a repeatable CLI demo, RDF/OWL artifacts, SPARQL examples, JSON explanations, tests, and a README. No web server, database, distributed services, or production deployment is planned initially.

## Architecture and responsibilities

### Architecture diagram

![Application architecture: demo computes results; explain and query inspect saved outputs.](docs/diagrams/architecture.svg)

[Open the architecture diagram](docs/diagrams/architecture.svg). The SVG is embedded as an image so it does not require Mermaid support. Each command delegates to the relevant application, knowledge, and reporting services within one Java process.

### Data-flow diagram

![Demo data flow: JSON and OWL feed reasoning; Java applies evidence policy and exports separate reports.](docs/diagrams/data-flow.svg)

[Open the data-flow diagram](docs/diagrams/data-flow.svg). HermiT receives the ontology and RDF premises. The decision engine uses live entailment queries plus source evidence; it does not read `inferred.ttl` to calculate outcomes.

Plain-text flow, readable in any editor:

```text
make demo
  → Load and validate menu_data.json
  → Build asserted RDF and Java-resolved accepted ingredient links
  → Combine both graphs with food-ontology.owl
  → HermiT checks consistency and derives category/dish memberships
  → Java assesses requirements using live entailments and evidence policy
  → Save separate RDF/JSON reports and print the results

make explain → Read saved decisions.json → Display evidence and outcomes
make query   → Read saved RDF + a .rq file → Jena SELECT → Display facts
```

<details>
<summary>Mermaid source for the reasoning data flow</summary>

```mermaid
flowchart TD
    JSON[menu_data.json] --> INPUT[JSON loading and validation]
    INPUT --> RDF[Source RDF assertions and provenance]
    INPUT --> EVIDENCE[Declaration policy and nested recipe expansion]
    EVIDENCE --> ACCEPTED[Accepted ingredient links with evidence paths]
    OWL[OWL ontology and category hierarchy] --> REASONER[OWL API + HermiT]
    RDF --> REASONER
    ACCEPTED --> REASONER
    REASONER --> INFERRED[Selected inferred facts]
    REASONER -->|Live entailment queries| DECISION[Per-requirement dietary decisions]
    EVIDENCE --> DECISION
    DECISION --> REPORT[CLI and JSON explanations]
    RDF --> QUERY[Jena ARQ / SPARQL]
    ACCEPTED --> QUERY
    INFERRED --> QUERY
```

</details>

| Layer | Responsibility |
| --- | --- |
| Ingestion | Parse JSON, validate IDs, references, list statuses, and category/recipe cycles. |
| RDF mapping | Represent entities, direct relationships, declarations, catalog claims, and provenance as triples. |
| OWL modeling | Define category classes, subclass relationships, properties, and dish class restrictions. |
| Evidence resolution | Preserve competing declarations; determine accepted ingredients, completeness, and uncertainty under an explicit policy. |
| Nested expansion | Traverse recipes and products in Java; retain full ingredient paths and source identities. |
| Reasoning | Invoke HermiT through OWL API, check consistency, and retrieve entailments. |
| Decision engine | Evaluate each dietary requirement and combine results for a guest. |
| Explanation | Identify asserted facts, application-derived links, HermiT entailments, and policy caveats. |
| Query | Run SPARQL against exported asserted and inferred RDF. |

## Application design

The CLI uses the **Command pattern**. `CommandDispatcher` maps command names to implementations of the `Command` interface. Each handler validates its arguments and invokes the corresponding operation. Adding a command requires a handler and registration in `OwlReasoner`, rather than another conditional branch in the entry point.

Dependencies are supplied through constructors. `OwlReasoner` is the **composition root**: it creates and connects the objects, then calls the dispatcher. There is no dependency injection framework or new library for this pattern.

| Component | Responsibility | Boundary |
| --- | --- | --- |
| `OwlReasoner` | Java entry point; constructs and wires dependencies | No data processing or report formatting |
| `CommandDispatcher` | Selects a registered command; defaults to `demo` when no arguments are supplied | Does not know command implementation details |
| `DemoCommand` | Validates input/output arguments and invokes `DemoService` | Does not perform inference |
| `ExplainCommand` | Selects a saved decision by recipe and guest | Reads reports without regenerating them |
| `QueryCommand` | Loads saved RDF through the repository and invokes SPARQL | Does not invoke HermiT |
| `DemoService` | Loads input, maps source RDF, and coordinates original/substitution scenarios | Delegates reasoning, persistence, and formatting |
| `ScenarioRunner` | Resolves accepted ingredients, runs HermiT, and evaluates decisions for one scenario | No CLI or output-file responsibilities |
| `ScenarioResult` | Carries decisions, product assessments, and accepted/inferred RDF models | Owns and closes the two temporary models |
| `ReportRepository` | Writes RDF, JSON, and query-result files; reads saved decisions and RDF | No dietary policy or terminal formatting |
| `ConsoleReporter` | Prints help, scenario tables, explanations, and completion messages | No file reading or reasoning |

The domain classes retain their existing responsibilities: `MenuData` validates input, `EvidenceResolver` constructs accepted ingredient paths, `HermitReasonerService` queries the reasoner, and `DecisionEngine` applies the dietary policy.

## Command entry and dispatch

```mermaid
flowchart TD
    MAKE[Makefile task] --> MAVEN[Maven exec:java]
    MAVEN --> ENTRY[OwlReasoner.main]
    ENTRY --> WIRING[Create services and command handlers]
    WIRING --> DISPATCH[CommandDispatcher]
    DISPATCH --> DEMO[DemoCommand]
    DISPATCH --> EXPLAIN[ExplainCommand]
    DISPATCH --> QUERY[QueryCommand]
    DISPATCH --> HELP[help / --help: ConsoleReporter]
```

Maven's configured main class is `com.example.menu.OwlReasoner`. Existing Makefile tasks and CLI arguments are unchanged. Creating the application objects does not load input files or initialize HermiT; those operations happen only on the demo execution path.

### `make demo`: calculate and export results

1. `DemoCommand` parses the input and output paths, defaulting to `data/menu_data.json` and `output`.
2. `DemoService` loads and validates the JSON through `MenuData`, then maps it to asserted RDF through `RdfMapper`.
3. For the original menu and each supplied substitution independently, `DemoService` calls `ScenarioRunner`.
4. `ScenarioRunner` uses `EvidenceResolver` to expand nested recipes and build accepted ingredient links.
5. `HermitReasonerService` combines the ontology, asserted RDF, and accepted links; validates OWL 2 DL conformance; checks consistency; and retrieves inferred individual types.
6. `DecisionEngine` queries the live reasoner and evaluates declarations, completeness, conflicts, and guest requirements. It does not read `inferred.ttl` to make decisions.
7. `ScenarioRunner` returns a `ScenarioResult` containing recipe/guest decisions, product assessments, and accepted/inferred RDF. Its HermiT instance is disposed before returning.
8. `DemoService` passes that result to `ReportRepository` to write the artifacts and execute the saved SPARQL examples, then to `ConsoleReporter` to print the scenario table.
9. The result's temporary RDF models are closed after export. After all scenarios, the repository writes `all-decisions.json`, the console prints the output location, and the shared asserted model is closed.

Each scenario has a fresh evidence resolver and reasoner. Substitutions do not accumulate. The original scenario writes directly under `output`; substitutions write under `output/scenarios/S01` through `S04` for the supplied dataset.

### `make explain`: read a saved explanation

For example:

```sh
make explain RECIPE=pesto-pasta GUEST=sam SCENARIO_DIR=output/scenarios/S01
```

```text
ExplainCommand
    → ReportRepository.readDecisions(scenario directory)
    → decisions.json deserialized into Decision objects
    → Find the matching recipe and guest
    → ConsoleReporter.explanation(decision)
    → Print outcome, requirement assessments, evidence, and caveats
```

This command does not reload the menu JSON or ontology and does not run HermiT. It displays results from the previous demo run. A missing report file fails during reading; an unmatched recipe/guest produces an explicit error.

### `make query`: query saved RDF

```text
QueryCommand
    → ReportRepository.readGraph(scenario directory)
    → Load asserted.ttl + accepted-evidence.ttl + inferred.ttl
    → SparqlQueryService.select(graph, query file, output)
    → Jena executes SELECT and prints the result
    → Close the loaded graph
```

The default query is `queries/ingredient-evidence.rq`; override it with `QUERY`. The CLI query reads a union of the three saved graphs. During demo export, `ingredient-evidence.txt` is also queried from the combined model, while `inferred-categories.txt` is queried from the inferred model alone.

| Command | Reads | Runs HermiT? | Writes reports? |
| --- | --- | --- | --- |
| `demo` | Input JSON, OWL ontology, and query files | Yes, once per scenario | Yes |
| `explain` | Saved `decisions.json` | No | No |
| `query` | Saved RDF exports and a SELECT query file | No | No |
| `help` / `--help` | No data files | No | No |

Run `make demo` after changing the input or ontology before asking for an updated explanation or query result. `explain` and `query` do not refresh stale artifacts automatically. `make verify` runs tests followed by the full demo; build/test/clean tasks use Maven lifecycle goals rather than the CLI dispatcher.

## Project structure

Key files are `pom.xml` for dependencies and build configuration, `Makefile` for common tasks, `data/menu_data.json` for source records, and `ontology/food-ontology.owl` for the domain ontology. `OwlReasoner.java` is the application entry point.

Java code lives under `src/main/java/com/example/menu/`:

| Package | Purpose |
| --- | --- |
| `cli` | Command dispatch and argument handling |
| `application` | Demo coordination and isolated scenario execution |
| `ingestion` | JSON loading and structural validation |
| `knowledge` | RDF mapping, OWL/HermiT integration, and SPARQL |
| `evidence` | Source declarations and nested ingredient paths |
| `decision` | Dietary evaluation and guest outcomes |
| `model` | Decision and assessment records |
| `reporting` | Report persistence and console output |

SPARQL examples live in `queries/`, tests in `src/test/java/`, and generated artifacts in `output/`. This is a package-level guide rather than a complete file inventory.

## Libraries and tooling

| Technology | Role | Version approach |
| --- | --- | --- |
| Java | Application code and typed records | Java 21 language target; verified on installed Java 25.0.4. |
| Maven | Build, dependency management, and tests | Use installed Maven; pin plugin versions in `pom.xml`. |
| OWL API | Load/build OWL ontologies and access reasoner APIs | Verified: `5.1.7`. |
| HermiT | Genuine OWL classification, entailment, and consistency checking | Verified: `1.4.3.517`. |
| Jackson | Parse input JSON and serialize decision reports | Pinned: `2.17.2`. |
| Apache Jena ARQ | RDF loading and executable SPARQL queries | Pinned: `4.10.0`; shared dependency conflicts resolved explicitly. |
| JUnit 5 | Reasoner integration and decision-policy tests | Pinned: `5.10.3`. |

HermiT's [published Maven metadata](https://central.sonatype.com/artifact/net.sourceforge.owlapi/org.semanticweb.hermit/1.4.3.517) declares OWL API `5.1.7`. This is a tested compatibility baseline, not a latest-version claim. Integration tests exercise actual HermiT reasoning on this machine. Commons Codec `1.16.0`, Caffeine `3.1.8`, and SLF4J `1.7.36` are explicitly aligned with Jena; see the README for details.

RDF and OWL are standards, not libraries. OWL API is an ontology API, not a reasoner. HermiT performs OWL inference. Jena supplies RDF/SPARQL capabilities and will not be presented as the OWL 2 DL reasoning engine.

SHACL and Protégé are optional future aids. SHACL could validate graph structure; Protégé could inspect the ontology. Neither is required for the initial CLI.

## Where RDF fits

RDF represents entities and relationships as subject–predicate–object triples. Use stable, case-sensitive IRIs based on source IDs, with separate namespaces for categories, food entities, and sources.

Illustrative source assertions (prefix declarations omitted):

```turtle
food:party-salad food:hasComponent food:pesto-pasta .
food:pesto-pasta food:hasComponent food:basil-pesto .

food:basil-pesto food:hasDeclaration food:D01 .
food:D01 food:assertedBy source:maker-sheet ;
         food:listStatus "complete" ;
         food:declaresIngredient food:parmesan .
```

Declarations remain distinct resources. D06 and D07 must not be collapsed into one tomato-sauce ingredient list. Catalog labels remain source-attributed claims, not verified dietary classifications.

Keep `hasComponent` direct. Java expands nested paths explicitly; it does not silently redefine direct composition as transitive.

## Where OWL fits

Model categories as OWL classes, ingredients as individuals, and the supplied category hierarchy as subclass axioms. Do not invent extra dietary classifications.

Illustrative OWL expressed in Turtle (prefix declarations omitted):

```turtle
category:Cheese rdfs:subClassOf category:Dairy .
category:Dairy rdfs:subClassOf category:Animal .
food:parmesan rdf:type category:Cheese .

food:DairyContainingDish owl:equivalentClass [
    a owl:Class ;
    owl:intersectionOf (
        food:Recipe
        [ a owl:Restriction ;
          owl:onProperty food:hasAcceptedIngredient ;
          owl:someValuesFrom category:Dairy ]
    )
] .
```

HermiT can derive that Parmesan is Dairy and Animal. Given an accepted ingredient link from a recipe to Parmesan, it can also derive membership in `DairyContainingDish`.

Java computes accepted ingredient links using source policy and nested expansion. Those links are application-derived premises, not HermiT discoveries. Category inheritance and restriction-based dish classification are HermiT entailments.

The application validates OWL 2 DL conformance before reasoning. Using a DL reasoner does not mean the ontology necessarily needs expressivity beyond narrower profiles. The README explains EL, RL, QL, and DL, the selected model, and practical tradeoffs without claiming implementation of every profile.

## Evidence and dietary policy

OWL uses the Open World Assumption: a missing prohibited ingredient is not proof that none exists. Source completeness and trust decisions belong to the application policy.

Implemented policy:

- Preserve all declarations and their sources; no source priority is supplied.
- A catalog claim alone cannot establish suitability.
- A complete list describes all direct items according to its source; nested components require their own completeness checks.
- Partial evidence cannot establish suitability, but an established prohibited ingredient can still establish unsuitability.
- Relevant disagreements between declarations produce uncertainty unless other accepted evidence already establishes unsuitability. Do not silently choose a source.
- Evaluate requirements independently. A dairy-related disagreement need not automatically make an unrelated nut-free result unknown; this requires an explicit, tested reconciliation rule.

| Outcome | Meaning |
| --- | --- |
| `SUITABLE` | All relevant paths are sufficiently complete and nonconflicting under the policy, with no excluded ingredient. |
| `UNSUITABLE` | Accepted evidence establishes at least one excluded ingredient. |
| `UNKNOWN` | Evidence is incomplete, conflicting, or insufficient to establish either other outcome. |

For a guest with multiple requirements: any `UNSUITABLE` result makes the overall result `UNSUITABLE`; otherwise any `UNKNOWN` makes it `UNKNOWN`; otherwise it is `SUITABLE`.

The implemented policy evaluates each declaration independently and returns its outcome only when all declaration outcomes agree; otherwise it returns Unknown. Missing declarations also mean Unknown. Accepted OWL ingredient links use the intersection of all declaration ingredient lists. The README documents the category-coverage assumption required for suitability. These are application policy decisions, not OWL entailments.

## Artifacts and reasoning lifecycle

1. Load and validate the input and ontology.
2. Map source records to RDF, preserving declarations and provenance.
3. Resolve evidence and expand nested recipe paths.
4. Add accepted ingredient links as explicit reasoning premises.
5. Create HermiT, check consistency, and retrieve selected entailments.
6. Evaluate requirements using evidence quality and live reasoner entailment queries; return a scenario result.
7. Persist RDF and JSON artifacts, execute SPARQL examples, print the scenario table, and release temporary models.

| Artifact | Contents |
| --- | --- |
| `ontology/food-ontology.owl` | Domain classes, properties, and logical restrictions; category hierarchy is loaded from input. |
| `output/asserted.ttl` | Source facts, category assertions/hierarchy, declarations, completeness, and provenance. |
| `output/accepted-evidence.ttl` | Application-resolved ingredient links and their supporting paths. |
| `output/inferred.ttl` | Selected additional facts returned by HermiT, excluding already asserted facts. |
| `output/decisions.json` | Guest/recipe outcomes, per-requirement results, evidence, and caveats. |
| `output/products.json` | Product assessments for each dietary requirement. |
| `output/scenario.json` | Scenario identity, replacements, policy ID, consistency/profile status, and inferred triple count. |
| `output/all-decisions.json` | All 60 guest/recipe decisions across the original menu and four substitutions. |
| `output/*-evidence.txt`, `output/inferred-categories.txt` | Results of the demo's executed SPARQL examples. |
| `output/scenarios/S01 ... S04/` | Separate artifacts for each substitution scenario. |

OWL can itself be serialized as RDF. File separation communicates purpose and provenance, rather than implying that OWL and RDF are unrelated formats.

Recreate reasoner state and regenerate outputs when input or ontology changes. No general incremental-reasoning guarantee is assumed. Evaluate substitutions in isolated scenarios so their facts and results cannot contaminate the original menu.

## Demo scenarios

| Scenario | Expected demonstration |
| --- | --- |
| Category inference | Parmesan → Cheese → Dairy → Animal, derived by HermiT. |
| Nested recipe | Party salad → pesto pasta → basil pesto → D01 → Parmesan, with source evidence. |
| Cashew substitution | Replacing basil pesto with cashew pesto removes the known animal ingredient but introduces a nut-free failure. |
| Partial declaration | House sauce D04 leaves chickpea stew uncertain when no known prohibited ingredient establishes failure. |
| Conflicting declarations | Tomato sauce D06 vs D07 preserves both sources and exposes the milk-related uncertainty. |
| Catalog claim | Basil pesto's catalog “vegan” label is compared with its declared Parmesan without overriding the declaration. |
| Complete compatible recipe | Creamy bowl demonstrates suitability under the documented completeness policy. |

Evaluate all supplied substitutions, including their effect inside nested recipes. Show both requirement-level and combined guest outcomes.
