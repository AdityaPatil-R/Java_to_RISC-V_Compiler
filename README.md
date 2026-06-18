# MiniJava → RISC-V Compiler

A four-stage compiler written in Java that lowers
[MiniJava](https://www.cambridge.org/resources/052182060X/MCIIJ2e/), a subset
of Java with classes, inheritance, single-dimension `int[]`, `boolean`, and
recursion, into RISC-V assembly.

## Pipeline

```
  MiniJava source
         │
         ▼  
typecheck.Typecheck ── Type checks initial Java input
         │
         ▼  
      j2s.J2S       ── Lowers Java to Sparrow IR
         │
         ▼  
     s2sv.S2SV      ── Performs linear-scan register allocation, converting to Sparrow-V
         │
         ▼  
     sv2v.SV2V      ── Does frame layout and instruction selection to convert to RISC-V
         │
         ▼ 
     RISC-V .s
```

Each stage is a standalone `main` that reads stdin and writes stdout, so they
compose with shell pipes.

## Build

Requires JDK 8 or newer.

```bash
javac -d build $(find . -name '*.java')
```

## Run

To type-check a program:

```bash
java -cp build typecheck.Typecheck < examples/Factorial.java
```

To compile a program end-to-end:

```bash
java -cp build j2s.J2S < examples/Factorial.java | java -cp build s2sv.S2SV | java -cp build sv2v.SV2V > Factorial.s
```

Any individual stage can also be invoked on its own, e.g. `s2sv.S2SV` accepts
Sparrow IR on stdin.

The resulting `.s` file runs on the [Venus](https://venus.cs61c.org/) RISC-V
simulator (the course-provided `venus.jar` works too):

```bash
java -jar venus.jar Factorial.s
```

## Layout

```
typecheck/   Stage 1 — MiniJava type checker
j2s/         Stage 2 — MiniJava → Sparrow 
s2sv/        Stage 3 — Sparrow → Sparrow-V 
sv2v/        Stage 4 — Sparrow-V → RISC-V 

minijava/    JTB/JavaCC-generated MiniJava parser + AST + visitors
IR/          JavaCC-generated Sparrow/SparrowV parser + AST + visitors
sparrowv/    SparrowV AST + visitors

examples/    Sample MiniJava programs (see below)
```

## Examples

`examples/Basic.java` — minimal class + method returning `1`. Useful for
verifying the pipeline end-to-end.

`examples/Factorial.java` — recursive factorial of 10, prints `3628800`.
Exercises method calls, recursion, control flow, and integer arithmetic.

Try:

```bash
java -cp build typecheck.Typecheck < examples/Basic.java
java -cp build j2s.J2S < examples/Factorial.java | head
```

Note: This project was done using homeworks and resources from COM SCI 132: Compiler Construction at UCLA