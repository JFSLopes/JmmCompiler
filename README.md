# Compilers Project

## Overview

This project is the result of a comprehensive implementation of a compiler pipeline, covering parsing, semantic analysis, intermediate representation (IR) generation, and final code generation targeting the **Jasmin** assembly language.

## Features

### Full Implementation

- Lexical and syntax analysis
- Semantic analysis and symbol table management
- Intermediate representation (IR)
- Optimization passes
- Jasmin code generation

### Optimizations

Two major optimizations were implemented:

- **Constant Propagation**  
  Variables that are assigned constant values and not altered later are propagated to reduce unnecessary memory usage and improve runtime performance.

- **Constant Folding**  
  Compile-time evaluation of constant expressions (e.g., `3 + 4` is replaced with `7`) to reduce computation during execution.

These optimizations lead to a leaner, faster, and more efficient bytecode.

### Efficient Jasmin Code Generation

The code generator produces efficient low-level code by leveraging low-cost Jasmin instructions, improving performance and reducing bytecode size.

Implemented Jasmin-specific improvements:

- **Low-Cost Load and Store Instructions**
    - `iload_<n>`, `istore_<n>`, `aload_<n>`, `astore_<n>`  
      Used when accessing local variables at indices 0–3, replacing generic `iload`, `istore`, etc.

- **Constant Loading**
    - `iconst_0`, `iconst_1`, ..., `iconst_5`
    - `bipush`, `sipush`, `ldc`  
      Constants are loaded using the most efficient instruction based on the constant’s size.

- **Increment Instructions**
    - `iinc`  
      Replaces verbose expressions like `i = i + 1` with `i++` style bytecode for efficiency.

- **Conditional Branch Optimization**
    - `iflt`, `ifne`, `ifeq`, etc.  
      Used in place of `if_icmplt`, `if_icmpne`, etc., when one operand is zero, reducing instruction complexity and stack manipulation.

## Conclusion

This project successfully implements a fully functional compiler with thoughtful optimizations and efficient Jasmin code generation. The resulting bytecode is compact, fast, and adheres to best practices in low-level JVM assembly.

| Name              | Number    | E-Mail                  | Work |
|-------------------|-----------|--------------------------|-----|
| Mário Araújo      | 202208374 | up202208374@up.pt       | 33%  |
| José Lopes        | 202208288 | up202208288@up.pt       | 33%  |
| Alexandre Santos  | 202108671 | up202108671@up.pt       | 33%  |