envelope_version=1
sender_type=plan
sender_id=plan-08-messaging-concept
epic=libraries-iteration-2
kind=candidate-lesson
created=2026-12-11T14:46:42Z

component=doc-concepts
category=anti-pattern
source=pr-comment 53df69 (coderabbit, PR 148, doc/concepts/module-structure.adoc:100, fixed)

# Cardinality words must match across concept, ADR and requirement

## What happened

The module structure concept and ADR 0014 D5 said every type maps to one channel; GDR-MSG-5 said at most one, and the
messaging concept treated an unmapped type as possible. Fixed: all say "at most one".

## Rule

When the same rule appears in a concept, an ADR and a requirement, check that the cardinality words (every, exactly
one, at most one) agree in all three.
