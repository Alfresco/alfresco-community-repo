# Same-millisecond ids from `java-uuid-generator` 5.1.0 (v7)

2026-12-11. `SameMillisecondCheck.java` (this folder) makes 2,000 ids with `Generators.timeBasedEpochGenerator()` in a loop and prints groups that share the same 48-bit timestamp. Run: `java -cp ~/.m2/repository/com/fasterxml/uuid/java-uuid-generator/5.1.0/java-uuid-generator-5.1.0.jar SameMillisecondCheck.java`.

Output (two groups, first four ids of each):

```
01a264a7-a8e4-711d-be3c-126d6760cca0
01a264a7-a8e4-711d-be3c-126d6760cca1
01a264a7-a8e4-711d-be3c-126d6760cca2
01a264a7-a8e4-711d-be3c-126d6760cca3
--
01a264a7-a8e5-707b-8151-c886b07acf36
01a264a7-a8e5-707b-8151-c886b07acf37
01a264a7-a8e5-707b-8151-c886b07acf38
01a264a7-a8e5-707b-8151-c886b07acf39
sorted=true
```

Ids in the same millisecond share all bits except a counter in the last byte, so they are guessable from one another. That is why the generator must not replace `GUID.generate()`, which feeds security tokens. One process, one thread; contention was not tested.
