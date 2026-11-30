# PSSGen Language Support

PSSGen reads a PSS description, randomly solves the constraints of the root
action and of the actions it traverses, and writes the expanded `exec`
target templates to a test file. This document lists, per chapter of the
Accellera Portable Test and Stimulus Standard (LRM), which constructs PSSGen
handles and how.

LRM references are the section numbers of PSS 3.1, the edition the PSSGen
sources cite.

## How To Read The Entries

Each entry names a construct in bold, followed by its status, and lists below it
the LRM sections and, where they apply, a Message, a Test and Notes.

Status:

* 🟢 **supported** - works as the LRM describes, as far as the listed test shows.
* 🟡 **partial** - accepted, but the behavior deviates from the LRM in the way the
  Notes describe. These entries are set apart in a warning box.
* 🔴 **unsupported** - PSSGen stops with the message under Message.

A construct that has no entry has no test. PSSGen may accept it, but
nothing checks what it does.

Message:

* A PSS-ERROR is printed as `[<seconds>s] PSS-ERROR: [<ID>] <text>` and is
  identified here by its ID in brackets plus the text, e.g.
  `[ACTION] pre_solve is only valid in action`.
* A Fatal message carries no ID. It is printed as
  `<Class>.<method>(), Ln<N>: <text>` and is identified here by
  `<Class>.<method>()` plus the text. The `Ln<N>` part is a source line of
  PSSGen and changes between builds, so do not match on it.
* A construct that a method of `PSSGenVisitor` rejects is reported as
  `[UNSUPPORTED] <file>:<line>:<col>: PSSGenVisitor.<method>(): Syntax is not yet supported: '...'`,
  with the line and the column (counted from 0) where the construct starts.
  The entries leave out the location.
* `[OVERCONSTRAINT] '...' is over-constrained` names the field by its path
  from the root component, `pss_top.root_a.sub_a.k`, and the `[RANDOMIZE]`
  message of a solve names the action so, `pss_top.root_a.sub_a`. An element
  of an array or list has the path of the collection and its index,
  `pss_top.root_a.sub_a.a[0]`
  (tests/errors/overconstraint-element-path, rand-list-overconstraint). An
  attribute of a flow object is named through the output reference to the
  object, or else through the first reference bound to it,
  `pss_top.root_a.send_a.o.v`. An inferred action, which no handle names, has
  the name of its type under the action whose activity it completes, where
  `do <type>;` would put it
  (tests/errors/overconstraint-inferred-action-path,
  overconstraint-inferred-action-array, randomize-inferred-action-path,
  flow-reuse-no-completion-propagate).
* `'...'` (or `...` where the message has no quotes) stands for text copied
  from the input, usually the construct as written with white space removed.
  The messages of PSS 3.1 Section 7.2.1, and those about one flow object
  reference that end with its declaration (action inference, its default
  constraints, a state or stream reference), quote it on one line as the
  source writes it, with one space where the source has white space or a
  comment; the `[UNSUPPORTED]` message of an array of references has the
  white space removed.
* A parse error is `[SYNTAX] '...'`, where the text gives file, line, column
  and the parser's reason.

PSSGen stops at the first such message, except for the constructs listed in
[Inputs with several unsupported constructs](#inputs-with-several-unsupported-constructs).

Test: a directory under `tests/` whose `test.pss` uses the construct.
"(skipped)" marks a test whose `test.cfg` has a `skip =` line; the harness does
not run it, and the Notes give the reason. #nn names a GitHub issue.

## Lexical Conventions

- **Comments `//` and `/* */`**: 🟢 supported
  - LRM: 4.1
  - Test: tests/samples/test_demo

- **Keywords of PSS 3.1 Table 3, including the 17 added since PSS 2.0: `annotation`, `atomic`, `concat`, `cover`, `dist`, `eventually`, `float32`, `float64`, `monitor`, `mutable`, `numeric`, `overlap`, `pre_body`, `randomize`, `soft`, `this`, `yield`**: 🟢 supported
  - LRM: 4.4
  - Message: `[SYNTAX] '...'; '...' is a reserved keyword (PSS 3.1 Section 4.4)`
  - Test: tests/errors/lrm30-reserved-keyword, tests/errors/lrm30-this-declared, tests/errors/lrm31-reserved-keyword, tests/samples/test_init_name
  - Notes: A keyword cannot be the name of a declaration. A parse error at one of the 17 keywords gets the suffix of the Message, also when the keyword starts a construct in a place where the grammar does not allow it, such as `yield;` in an activity. Annotation types (see Data Types), soft constraints (see Randomization And Constraints), `mutable` component fields (see Components And Actions) and the `numeric` type category of a template type parameter (see Template Types) or of a function parameter (see Exec Blocks) parse; `soft` before anything but an expression, e.g. `soft foreach`, is a parse error at the token after it. `init` is no keyword of PSS 3.1 (Table 3 does not list it) and is a legal name; for `exec init` see the entry under Exec Blocks.

> [!WARNING]
> **Sized and based numbers (`8'b01101010`, `2'b10`, `'h8045`, `4'sd12`)**: 🟡 partial
> - LRM: 4.6.1
> - Message: `[PSS 3.1 Section 4.6.1] The size <n> of the number '...' is larger than 16777216, the largest size PSSGen takes`
> - Test: tests/issues/35, tests/samples/4_6_Numbers/test_size_truncation, tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_sized_signed_literals, test_unsized_wide_literals, tests/errors/number-size-too-large, src/test/java/pssgen/value/PSSNumberTest.java
> - Notes: `'h` numbers are in tests/samples/test_demo (softconfig.pss). A sized number keeps the low bits that its size gives, `4'hFF` is 15, and with `s` it is the two's-complement value of those bits: `4'sd12` is -4, `4'shFF` -1, `8'sh80` -128. Constraints, field initializers and exec blocks read these values (test_sized_signed_literals). Next to an unsigned operand of a comparison a negative number of this kind has the unsigned value of its bits (8.7.1), in a constraint too: see the entry on the bit size and signedness of an expression; for a cast of such a number see the entry on a cast to an integer type. The size may hold underscores, `1_6'hFFFF` has 16 bits. The size is at most 16777216 (2^24), where 4.6.1 sets no largest size; a larger size stops the run with the Message, which starts with the file, line and column of the number. An unsigned number smaller than the size is padded with zeros, `8'hF` is 15. A signed hexadecimal, octal or binary number smaller than the size is sign-extended by the leftmost bit of its digits, which give 4, 3 and 1 bits each, every digit written counted, leading zeros too: `8'shF` is -1, `8'sh0F` 15, `8'sh8` -8, `8'sb101` -3, `8'sb0101` 5, `8'so7` -1, `8'so17` 15, `12'shFF` -1 and `12'sh0FF` 255; digits as wide as the size or wider are not extended, `16'sh8000` is -32768 and `8'sh180` -128. Decimal digits have no bit width, so a signed decimal number is padded with zeros and is negative only when the top bit of its size is set: `8'sd12` is 12 and `8'sd200` -56. That is PSSGen's reading: 4.6.1 does not say how many bits the digits of the original number have. A based number without a size is unsigned, `'d12` and `'o14` included, and signed with `s`; an unsized number is never negative, `'shFF` is 255. An unsized number has 65 bits, the width of `int` in PSSGen (see the entry on `int` without a width), and more when its value needs them, with a sign bit when it is signed: `18446744073709551616` is `int[66]` and `0x3_FFFF_FFFF_FFFF_FFFF` `bit[66]`. Such a number keeps its value in expressions and in wider targets, and a cast to `bit[65]` truncates it.

- **A digit string that is no legal number, e.g. `01234567890`**: 🟢 supported
  - LRM: 4.6
  - Test: tests/samples/4_6_Numbers/test_octal (skipped)
  - Notes: Rejected with `[SYNTAX] '...'`, as the LRM requires. The test is skipped because its own input contains this literal; its golden also has wrong values.

- **Floating-point constants `1.5`, `2.5e+10`, `1e-3`**: 🔴 unsupported
  - LRM: 4.6.2
  - Message: `[UNSUPPORTED] floating-point constant (PSS 3.1 Section 4.6.2) is not yet supported: '...'`
  - Test: tests/errors/lrm30-float-constant
  - Notes: The message starts with the file, line and column of the constant; a constant in a template reference `{{...}}` has none. `1..5` stays a range and `1.e5` is no constant (a digit is needed on each side of the point).

- **Quoted `"..."` and triple-quoted `"""..."""` strings**: 🟢 supported
  - LRM: 4.7
  - Test: tests/samples/test_multi_constraint
  - Notes: The characters between the delimiters of a triple-quoted string are its value as written, double quotes included: `"""say "hi" now"""` is `say "hi" now`.

- **Escape sequences in quoted strings, in expressions and in target templates**: 🟢 supported
  - LRM: 4.7
  - Message: `[PSS 3.1 Section 4.7] illegal escape sequence '...' in string literal ...`
  - Test: tests/samples/4_7_String_literals
  - Notes: Each escape of Table 4 becomes one character; an escape not in the table is the error under Message. A quoted target template is inserted without its quotes. Triple-quoted strings have no escapes.

- **Mustache `{{...}}` in a triple-quoted string expression, e.g. `static const string C2 = """C1={{C1}}""";` or `f("""a={{a}}""")`**: 🔴 unsupported
  - LRM: 4.7.1
  - Message: `[UNSUPPORTED] special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1) is not yet supported: '...'`
  - Test: tests/errors/lrm31-string-mustache, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of the `{{` and quotes the mustache up to its `}}` or to the end of its line, whichever comes first. A mustache opens and ends as in a target template (see the next entry); a `{{` that starts no mustache is text, and so is the whole of a string without special elements; a triple-quoted string expression keeps its double quotes, `"""say "hi" now"""`. A string is read from left to right, and only the first special element in it that is reported gets a message. For the other special elements in a string expression see the control-flow directive and embedded comment entries.

- **Mustache `{{...}}` whose text is not a reference path that PSSGen expands, e.g. `{{a + b}}`, `{{l[i + 1]}}` or `{{}}`, in a target template**: 🔴 unsupported
  - LRM: 4.7.1.1
  - Message: `[UNSUPPORTED] mustache expression (PSS 3.1 Section 4.7.1.1) is not yet supported: '...'`
  - Test: tests/errors/lrm31-mustache-expression, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: A target template expands a reference path whose indexes are identifiers or numbers, with white space around it or not (see `{{field}}` under Target Templates); any other mustache text is reported, including an index expression such as `{{l[i + 1]}}`, a bit slice, `{{x[3:0]}}`, white space inside the path, `{{a . b}}`, and text that does not start with an identifier or `::`, `{{ 0 }}`. A mustache runs from a `{{` to the first `}}` after it, on the same line or a later one, and opens at the last `{{` before that `}}`: `{{{x}}}` is `{`, the mustache `{{x}}` and `}`, and in `{{ note {{x}}` the first `{{` is text, as is a `{{` that no `}}` follows. So a C initializer such as `{{1, 2}, {3, 4}}` is reported. The message starts with the file, line and column of the `{{` and quotes the mustache up to its `}}` or to the end of its line, whichever comes first.

- **Control-flow directive `{% if (...) %}`, `{% repeat (...) %}`, `{%%}` and the others of Table 5**: 🔴 unsupported
  - LRM: 4.7.1.2
  - Message: `[UNSUPPORTED] control-flow directive (PSS 3.1 Section 4.7.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-directive, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: In every triple-quoted string: a target template, a string expression or another string, such as the message of a `compile assert`. The message starts with the file, line and column of the `{%` and quotes the directive up to its `%}` or to the end of its line, whichever comes first; in a run of braces the directive opens at the last brace, so `{{%` is `{` and a directive. A quoted string `"..."` has no special elements, so `{%` there is text.

- **Embedded comment `{# ... #}` or `{#}` in a triple-quoted string**: 🔴 unsupported
  - LRM: 4.7.1.3
  - Message: `[UNSUPPORTED] embedded comment (PSS 3.1 Section 4.7.1.3) is not yet supported: '...'`
  - Test: tests/errors/lrm30-embedded-comment
  - Notes: In every triple-quoted string: a target template, a string expression or another string, such as the message of a `compile assert`. The message starts with the file, line and column of the `{#`, and quotes the comment up to its `#}` or to the end of its line, whichever comes first; in a run of braces the comment opens at the last brace, so `{{#` is `{` and a comment. A quoted string `"..."` has no special elements, so `{#` there is text.

- **Empty `{}`, value list `{1, 2}` and map `{1: 2}` literals**: 🟢 supported
  - LRM: 4.8.1-4.8.3
  - Message: `[PSS 3.1 Section 4.8.1] <file>:<line>:<col>: The value {  } given to parameter '...' of '...' is an empty collection; a value of type array<...> has <n> elements` (also `returned by '...'`)
  - Test: tests/samples/test_function_chaining, tests/issues/77, tests/errors/empty-literal-array-parameter, tests/errors/empty-literal-array-named-size
  - Notes: `{}` is an empty collection of a list, set or map type (4.8.1), also as the argument of a function, as the default value of a parameter and as the value a function returns. An array has the elements of its size, so `{}` given to a parameter of an array type, or returned as one, is the error under Message; for a size that is not built of literals the message ends in `has the elements of its size`.

- **Structure literal `{.a = 1}`**: 🔴 unsupported
  - LRM: 4.8.4
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitAggregate_literal(): Syntax is not yet supported: '...'`

## Data Types

- **`bit` and `int` with a width `[N]`, rand and non-rand**: 🟢 supported
  - LRM: 7.2
  - Test: tests/samples/7_2_Integer_types/test_rules
  - Notes: `bit` is unsigned and 1 bit wide by default, and `int[N]` is signed. The width must be a decimal number without underscores and without a leading `0`, from 1 to 16777216; see the next four entries.

- **Two-bound width `bit[N-1:0]`, `int[msb:lsb]`**: 🟢 supported
  - LRM: 7.2.1
  - Message: `[PSS 3.1 Section 7.2.1] <file>:<line>:<col>: The two-bound width '...' was removed in PSS 3.1; write the single-bound width '...': '...'`
  - Test: tests/errors/two-bound-width, two-bound-width-cast, two-bound-width-element, two-bound-width-lower-bound, two-bound-width-expression, two-bound-width-several-names, src/test/java/pssgen/frontend/IntegerWidthTest.java
  - Notes: Rejected, as the LRM requires: PSS 3.1 removed the two-bound form (Syntax 9; deprecated since PSS 2.0), and a width is a single expression, `bit[8]` for `bit[7:0]`. Every two-bound width is the error, whatever its lower bound, in a field or variable declaration, a cast, the element or key type of a collection, a function parameter or return type, an annotation attribute and a parameter of an annotation usage; in an enum base type or a typedef, which PSSGen does not support, the message of that construct comes first. The message starts with the file, line and column of the construct that holds the type (the field declaration with its qualifiers, the cast, the function prototype, ...) and quotes it on one line as the source writes it: its tokens in order, with one space where the source has white space or a comment between two of them, e.g. `'rand bit[4:0] mode;'`, and `'rand bit[8:1] a, b;'` for a declaration of two names on two lines with a comment between them (tests/errors/two-bound-width-several-names). The single-bound width it names is computed from the text of the bounds: when both are integer numbers, |msb - lsb| + 1 as a decimal number (`bit[4:0]` gives `bit[5]`, `bit[12:4]` gives `bit[9]`, `bit['h1F:0]` gives `bit[32]`); with lower bound 0, `E` for an upper bound written `E-1` (`bit[p::N-1:0]` gives `bit[p::N]`) and `E+1` for any other upper bound `E`; with another lower bound `L`, `E-L+1`. `E` is written `(E)` when its operator binds less tightly than `+` (a shift, relational, equality, bitwise, logical or conditional operator), e.g. `bit[(a<<2)+1]` for `bit[a<<2:0]`.

- **Width that is a constant expression or a number other than a plain decimal number: `bit[2+2]`, `bit[N]`, `bit[0x4]`, `bit[1_6]`**: 🔴 unsupported
  - LRM: 7.2.1
  - Message: `[UNSUPPORTED] width that is not a plain decimal number (PSS 3.1 Section 7.2.1) is not yet supported: '...'`
  - Test: tests/errors/width-expression, tests/samples/7_2_Integer_types/test_width_expression (skipped), src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: PSSGen reads a width as a decimal number and does not evaluate a constant expression there. A decimal number with an underscore, `bit[1_6]` (4.6), and one with a leading `0`, which is an octal number, get the message too. The message starts with the file, line and column of `bit` or `int` and quotes the type, with its domain when it has one. The width of an annotation attribute is not read, as PSSGen disregards annotations, and gets no message. The sample is skipped because each of its widths gets the message.

- **Width of zero `bit[0]`, `int[0]`**: 🟢 supported
  - LRM: 7.2.1
  - Message: `[PSS 3.1 Section 7.2.1] <file>:<line>:<col>: The width of '...' is zero; a width is a constant positive integer value: '...'`
  - Test: tests/errors/width-zero, width-zero-cast, width-zero-element, src/test/java/pssgen/frontend/IntegerWidthTest.java
  - Notes: Rejected, as the LRM requires: a width is a constant positive integer value (7.2.1 c)). A width written `0` is the error wherever an integer type is written: in a field or variable declaration, a cast, the element or key type of a collection, a function parameter or return type, an annotation attribute and a parameter of an annotation usage. The message starts with the file, line and column of the construct that holds the type (the field declaration with its qualifiers, the cast, the function prototype, ...) and quotes it on one line as the source writes it, as the message of a two-bound width does, e.g. `'rand bit[0] mode;'`. A zero written another way, `bit[0x0]` or `bit[00]`, and an expression of value zero, `bit[1-1]`, get the message of the previous entry.

- **Width over 16777216: `bit[16777217]`, `bit[4294967296]`**: 🔴 unsupported
  - LRM: 7.2.1
  - Message: `[PSS 3.1 Section 7.2.1] <file>:<line>:<col>: The width <n> of '...' is larger than 16777216, the largest width PSSGen takes: '...'`
  - Test: tests/errors/width-too-large, width-too-large-int-range, width-too-large-cast, tests/samples/7_2_Integer_types/test_width_largest, src/test/java/pssgen/frontend/IntegerWidthTest.java
  - Notes: The LRM names no largest width (7.2.1 c)). PSSGen takes a width up to 16777216, the largest size of a sized number (4.6.1), so that a number can give every bit of a field; `bit[16777216]` is a field of that many bits (test_width_largest). A larger width is the error wherever PSSGen reads an integer type: in a field or variable declaration, a cast, the element or key type of a collection, a function parameter or return type. The message starts with the file, line and column of the construct that holds the type and quotes it on one line as the source writes it, as the message of a two-bound width does, e.g. `'bit [4294967296] f;'`. The width of an annotation attribute is not read and is not checked.

- **Value domain of ranges on the type: `int in [1..5]`, `[100..]`, `[..10]`, `[10..11, 30..31]`**: 🟢 supported
  - LRM: 7.2
  - Test: tests/issues/14, tests/issues/107_domain, tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_domain_bounds, test_domain_bounds_propagate
  - Notes: A field holds the values in the intersection of its width and its domain, e.g. `bit[4] in [..100]` holds 0 to 15 (tests/samples/7_2_Integer_types/test_rules). Each value and range bound is evaluated as a self-determined expression, at its own type, by 7.2.1 d) and 8.7.1: `rand bit[4] in [0..4'hF + 4'h1] w4` has the domain `[0..0]`, the bound `bit[4]` keeping the 4 low bits of 16, so w4 is 0, where integers of unlimited size give `[0..16]` and a draw from 0 to 15; with the `bit[8]` constants `p::C_A = 200` and `p::C_B = 100`, `rand int in [(p::C_A + p::C_B) >> 1] z` is 22, not 150 (w4 and z in test_domain_bounds; see the entry on the bit size and signedness of an expression); a part-select in a bound has its bit size when its own bounds are built of literals and constants: with `const bit[16] W = 0x1FF` and `const int K = 3` in package `p`, `rand bit[8] in [p::W[p::K:0] + 4'h1] a` is 0, the sum of two 4-bit operands (tests/issues/107_domain); a bound that holds a part-select with a bound of another form (a call, an index, `<<`) is evaluated on integers of unlimited size instead (see the same entry). A bound is a constant expression (7.2.1 Syntax 9, 8.2), and a field that is not a static constant is none: a bound that reads such a field of the type that declares the field with the domain is an error. `bit[8] lo = 4; rand bit[8] in [lo] b;` stops with `[PSS 3.1 Section 7.2.1] <file>:<line>:<col>: The domain bound 'lo' reads the field 'lo' of 'root_a'; a domain bound is a constant expression: 'rand bit[8] in [lo] b;'`, which gives the place of the name in the bound and quotes the bound and the declaration as the source writes them. The field may be declared after the bound, be `rand`, be read through `this`, be the first name of a path or the collection of an index, or stand in an index or an argument of a function; the domain may be that of the element type of a collection (tests/errors/domain-bound-field, domain-bound-field-declared-later, src/test/java/pssgen/frontend/DomainBoundConstantTest.java). Deviation: PSSGen checks no other operand of a bound. A bound that calls a function that is not pure, or reads a field of a flow object or a field through `comp`, is accepted and is evaluated when the domain is checked or solved, after `pre_solve` (for `comp` see tests/samples/11_3_1_Action_traversal_statement/test_comp_context_domain_bound; for a flow object tests/errors/domain-bound-flow-consumer). A bound of the domain of a local variable of an exec block that reads a field is accepted too, which no test covers.

> [!WARNING]
> **Default value of an integer type with a value domain, `bit[5] in [10..] f;`**: 🟡 partial
> - LRM: 7.2.1 b), 7.2.1 d), 7.2.1 e), 7.2.2, 8.5.9
> - Test: tests/samples/7_2_Integer_types/test_domain_default, test_single_bit, test_multi_bit; tests/errors/domain-default-named-bound, domain-default-initializer-outside, domain-default-no-value
> - Notes: The default value of a type whose value domain does not include 0 is the smallest value in the domain (7.2.1 d)), among the values of its width (7.2.1 e)): the examples of 7.2.2 give `bit[5] in [10..]` 10, `int in [-10..-5]` -10, `int[5] in [..-5]` -16 and `bit[5] in [1, 2, 4]` 1, and `int in [-10..5]`, which includes 0, 0 (f, h, i5, d and g in test_domain_default). `bit[8] in [300.., 5]` gives 5, `int[4] in [-20..-3]` -8 and `bit[4] in [7, 3]` 3; a range whose left bound is greater than its right bound is empty (8.5.9), so `bit[4] in [5..3, 9]` gives 9; the bounds are self-determined, so `bit[4] in [4'hF + 4'h3..]` gives 2 (b8, s4, sv, rv and b4); an open end stands for the smallest or largest value of the type at every width, so `bit[128] in [5.., 9]` gives 5 and `int[128] in [..-5, 3]` -2**127 (k128 and g128). A field of an action or a struct, the elements of a fixed-size array, `bit[4] in [3..5] a[2]` or `array<bit[4] in [3..5], 2>`, and a local variable of an `exec` block start with it; `pre_solve` reads it in a random field, and an initializer that names such a field reads it too (arr, arr2, s.e, lv_out, r_pre and fr). An initializer gives the field its own value (fi), and a value outside the domain then ends in `randomize fail`, as any value outside the domain of a non-rand field does (tests/errors/domain-default-initializer-outside). A domain that holds no value of the width has no smallest value: `bit[4] in [20..] y` starts with 0 and ends in `[OVERCONSTRAINT] 'pss_top.root_a.y' is over-constrained` (tests/errors/domain-default-no-value). A function parameter takes the value of its argument or of its default parameter value; the result of a function starts with the default of its type, which a call returns when the body ends without a `return` (no test covers either). PSSGen finds the default only where every bound is built of integer literals and the operators unary `-` and `~` and binary `+`, `-`, `*`, `&`, `|` and `^`. A bound that names a constant, calls a function or holds another operator gives the type the default 0, and a non-rand field of it without an initializer then ends in `randomize fail` when the domain does not include 0: `bit[5] in [p::K..] f` with `const int K = 10` starts with 0, where the LRM gives 10 (tests/errors/domain-default-named-bound).

- **Value domain on the element type of an array or list, `array<bit[8] in [1..3], 4> a`, `list<int in [0..7]> l`, and on an array field `bit[8] in [1..3] a[4]`**: 🟢 supported
  - LRM: 7.2, 7.9
  - Test: tests/samples/test_domain_elements, tests/samples/7_9_Collections/lists/test_list_rand_domain
  - Notes: Every element is kept in the domain. A list without `rand` is not random: the check warns that the constraint is meaningless, also when every element is in the domain, and a value outside the domain ends in `randomize fail`.

- **Value domain on the element, key or value type of a `set` or `map`, e.g. `set<bit[8] in [1..3]> s`, `map<bit[8] in [10..12], int> m`**: 🟢 supported
  - LRM: 7.2, 7.9
  - Test: tests/samples/test_domain_set_map, tests/errors/set-element-domain
  - Notes: Every element, key and value is kept in the domain. As for a list without `rand`, the collection is not random, so the check warns that the constraint is meaningless, and a value outside the domain ends in `randomize fail`.

- **Value domain item that is a single value, alone or with ranges: `bit in [1]`, `int in [0, 1]`, `bit[8] in [1, 4..6]`, `[7, 200..]`, `[..3, 5, 9..]`**: 🟢 supported
  - LRM: 7.2
  - Test: tests/samples/test_domain_single_value, tests/issues/24, tests/samples/7_2_Integer_types/test_multi_bit, test_single_bit, tests/samples/test_domain_single_value_with, tests/errors/domain-single-value-out-of-width, domain-single-value-negative-unsigned
  - Notes: On a rand field of an action or struct and on the element, key and value types of collections. An item outside the width of the type is never chosen; when no item is inside the width, a rand field ends in `[OVERCONSTRAINT]`. A non-rand field is only checked at solve time: a warning, and `randomize fail` when its value is outside the domain. A domain with a duplicated or overlapping item, such as `[1, 1]` or `[1..5, 3]`, does not finish under `-solver propagate` (nor under the default solver when it falls back to it); this solver defect also affects the range form and is not fixed by this entry. The value domain of a function parameter or of a local variable of an `exec` block is accepted and not checked, whatever its items; a local variable starts with the default of its type (see the entry on the default value of an integer type with a value domain). tests/samples/7_2_Integer_types/test_int stays skipped: its checks assume a 32-bit `int`.

- **Value domain on a `typedef`, `typedef bit[8] in [1, 3] t;`**: 🔴 unsupported
  - LRM: 7.2
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: '...'`
  - Test: tests/errors/domain-single-value-typedef

- **Value domain item with more than two bounds, `bit[8] in [1..2..3]`**: 🔴 unsupported
  - LRM: 7.2
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitDomain_open_range_value(): Syntax is not yet supported: '...'`
  - Test: tests/errors/domain-range-chain
  - Notes: Not an item of the LRM syntax; the grammar accepts it.

> [!WARNING]
> **`int` without a width**: 🟡 partial
> - LRM: 4.6.1, 7.2, 8.7.1, 8.7.2
> - Test: tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_int65_store, test_unsigned_compare; tests/samples/7_2_Integer_types/test_int_32_bits, tests/samples/4_6_Numbers/test_binary, test_decimal, test_hexadecimal (skipped)
> - Notes: PSSGen makes `int` 65 bits signed instead of 32, so it holds every 64-bit value, signed or unsigned: `int c = (1 << 63) - 1` is 9223372036854775807, and a `rand int` takes values outside -2147483648..2147483647. A value stored into an `int` keeps its low 65 bits, read as a signed number (see the entry on a value stored into an integer target): `int i = 1 << 64` holds -18446744073709551616 and `int i = 18446744073709551616` the same, where with 32 bits the LRM gives 0, and `int i = (1 << 64) + 1` holds -18446744073709551615, where the LRM gives 1 (test_int65_store). An unsized number has the same 65 bits, where 4.6.1 and Table 21 of 8.7.1 give it 32 (see the entry on sized and based numbers), so an expression with such an operand does not wrap at 32 bits: `(0xFFFFFFFF + 1) == 0` and `-1 == 0xFFFFFFFF` are false, where the LRM gives true (ovf and neghex in test_unsigned_compare). Neither width is reported. This is why the four tests are skipped; the goldens of the three 4_6_Numbers tests also contain values the LRM does not give. Values within 32 bits are in tests/samples/7_2_Integer_types/test_rules. See README, Known limitations.

- **Floating-point types `float32` and `float64`**: 🔴 unsupported
  - LRM: 7.3
  - Message: `[UNSUPPORTED] floating-point type (PSS 3.1 Section 7.3) is not yet supported: '...'`
  - Test: tests/errors/lrm30-float-type, tests/samples/7_3_Floating_point_types/test_float_field_not_instantiated
  - Notes: The message starts with the file, line and column of the type. A field of such a type is reported when the action, struct or component that holds it is instantiated, so a struct that no field has as its type, an action that is not traversed and a component without an instance may declare one, and nothing is reported (test_float_field_not_instantiated). A collection with such an element, key or value type is accepted until an element is created or read, as in tests/samples/7_9_Collections; a value list literal passed to a parameter of such a collection type holds the values as given, so `{1, 2}` passed to a `list<float32>` parameter has the size 2 (tests/samples/7_9_Collections/lists/test_list_float_parameter). A function parameter or return value of such a type is reported when the function is called. A local variable of such a type in a procedural block is reported when its declaration is executed, so one in a branch that is not taken is accepted.

- **`bool`, rand and non-rand; printed as `true`/`false` in templates**: 🟢 supported
  - LRM: 7.4
  - Test: tests/samples/7_4_Booleans/test_bool_type
  - Notes: `true` equals 1 and `false` equals 0 (tests/samples/7_4_Booleans/test_bool_default_scopes).

> [!WARNING]
> **`bool` operand of an arithmetic, shift or bitwise operator (`+ - * / % << >> & | ^`)**: 🟡 partial
> - LRM: 8.4, 7.4
> - Test: tests/issues/83, tests/issues/83_constraint, tests/issues/83_propagate
> - Notes: Table 10 of the LRM gives these operators integer operands only and defines no value for a Boolean operand, so such an expression is outside the LRM. PSSGen accepts it without a message and takes the operand as the integer 1 for `true` and 0 for `false`, in either operand position, in procedural code and in constraints with both solvers: with `bool b = true`, `b + 2` and `2 + b` are 3, `b * 3` and `3 * b` are 3, `b - 5` is -4 and `b + b` is 2. The result is an integer, not a `bool`.

- **Non-rand `int`, `bit`, `bool` or `string` field without initializer, referenced in a template or an expression**: 🟢 supported
  - LRM: 7.2, 7.4, 7.6
  - Test: tests/samples/7_4_Booleans/test_bool
  - Notes: The LRM default value: 0, `false`, `""`; an integer type whose value domain does not include 0 has the smallest value of the domain (see the entry on the default value of an integer type with a value domain). A `bool` struct field, array element and procedural variable also default to `false` (tests/samples/7_4_Booleans/test_bool_default_scopes).

- **`enum` with and without item values, at top level and in a component; rand enum fields; `e::ITEM`**: 🟢 supported
  - LRM: 7.5
  - Test: tests/samples/test_enum_declaration
  - Notes: An item also initializes a component data field (tests/samples/test_comp_field_enum_init). An item has the value it is written with at any size, so `0xFFFFFFFE` is 4294967294; the fields of an enum type with an item outside the 32-bit signed range are as wide as `int` (tests/samples/test_enum_item_wide).

- **Non-rand enum field without initializer, referenced in a template**: 🟢 supported
  - LRM: 7.5
  - Test: tests/samples/test_enum (skipped)
  - Notes: The first enum item, the LRM default. The test is skipped because its template names `outVal_2`, which the test does not declare.

- **Enum type with a domain `e in [A, B]`**: 🔴 unsupported
  - LRM: 7.5
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitScalar_data_type(): Syntax is not yet supported: '...'`

- **Enum type with a base type `enum e : bit[4] { ... }`**: 🔴 unsupported
  - LRM: 7.5.1
  - Message: `[UNSUPPORTED] enum base type (PSS 3.1 Section 7.5.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-enum-base
  - Notes: The message starts with the file, line and column of `enum`.

- **`string`; rand strings constrained with `==` and `in [...]`**: 🟢 supported
  - LRM: 7.6
  - Test: tests/samples/test_with_multi_constraint

- **String type with a domain `string in ["a", "b"]`**: 🔴 unsupported
  - LRM: 7.6
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitString_type(): Syntax is not yet supported: '...'`

- **String methods `size`, `find`, `find_last`, `find_all`, `lower`, `upper`, `split`, `chars`**: 🔴 unsupported
  - LRM: 7.6.3
  - Message: `[UNSUPPORTED] string method '...' (PSS 3.1 Section 7.6.3) is not yet supported: '...'`
  - Test: tests/errors/lrm30-string-method
  - Notes: Reported when the call is evaluated, with the file, line and column of the path the method is called on; a call in a template reference `{{...}}` has none. A call in code that is never evaluated (a branch or body that never runs, the initializer of a field of a type that is never instantiated) is not reported.

- **`chandle`**: 🔴 unsupported
  - LRM: 7.7
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitScalar_data_type(): Syntax is not yet supported: '...'`

- **`struct`: fields, nested field access, struct as function parameter and return value**: 🟢 supported
  - LRM: 7.8
  - Test: tests/issues/13
  - Notes: Comparison of struct values: see Operators.

> [!WARNING]
> **Arrays `T a[N]` and `array<T,N>`: initialization, assignment, `==`, `!=`, `in`, `[]`, `foreach`, `size()`, `sum()`, `to_list()`, `to_set()`**: 🟡 partial
> - LRM: 7.9.2, 8.4.2, 4.8.2, 8.3, 8.4.3, 20.3.2
> - Message: `[PSS 3.1 Section 8.4.2] '==' compares an array of N elements with a value list literal of M elements: '...'` (`'!='` for `!=`)
> - Message: `[PSS 3.1 Section 4.8.2] The value ... given to parameter '...' of '...' has M elements; a value of type array<T, N> has N` (`returned by '...'` for a returned value; `[PSS 3.1 Section 8.3] The array value ...` or `The list value ...` for the value of a variable; `The value ... (element I of ...)`, `(a key of ...)` or `(the value of key K of ...)` for a value inside the whole value)
> - Test: tests/samples/7_9_Collections/arrays, tests/errors/eq-array-literal-size, eq-array-literal-size-nested, ne-array-literal-size, ne-array-literal-size-nested, eq-array-function-result-size, eq-array-function-result-size-enum, ne-array-function-result-size-enum, array-size-zero, array-size-negative, function-array-parameter-size, function-array-return-size, function-array-parameter-size-nested, function-array-return-size-nested, function-array-return-variable-size, function-array-return-list-size, function-array-parameter-size-enum, function-map-array-key-size, function-map-array-value-size
> - Notes: An array declared with a size of 0 or less, e.g. `bit[8] arr[0]` or `bit[8] arr[4'sd12]` (`4'sd12` is -4), stops with `[ArrayInst] 'arr' is an array of size -4, which has no elements.`, which names the array but has no location. An array and a value list literal compared with `==` or `!=` have the same number of elements (8.4.2); a literal of another size is the error under Message, in procedural code and in constraints, with the literal on either side; an element of the literal that is itself a value list literal is checked in the same way against the matching element array. The check runs when the comparison is evaluated, on an array that is a field, a local variable, an element of a collection, or the result of a function of an array type whose elements are integers or enumeration items, or lists, arrays or maps of them, and whose sizes are built of literals, as defined below (tests/errors/eq-array-function-result-size; eq-array-function-result-size-enum and ne-array-function-result-size-enum for `mke() == {A, B}` and `mke() != {A, B}` with a `function array<e_t, 3> mke()`). The result of a function of such a type is an array of that type, to which the array methods apply: `mk().size()` and `mk().sum()` (tests/samples/7_9_Collections/arrays/test_array_function_result). The result of a function of an array of another element type, such as `string` or `bool`, is not checked and compares as a list; no test covers it. An assignment of a literal of another size stops with `[ArrayInst] The size of the array is different to the assigned aggregate literal.` (tests/errors/array-assign-empty), which has no location. An array or a list of enumeration items is passed to a parameter of that type and returned by a function of that type (tests/samples/7_9_Collections/arrays/test_enum_collection_parameter). A value list literal of another size given to a parameter of an array type of integers whose size is built of literals, or returned by a function of such a type, is the second Message, which starts with the file, line and column of the call (4.8.2, with 8.4.3 for the type of a parameter and of a return expression; tests/errors/function-array-parameter-size, function-array-return-size); so is a literal of another size inside such a value, an element of an array or a list or a key or value of a map, which the Message names with its place in the whole value, as `(element 1 of { { 1, 2, 3 }, { 4, 5 } })` (tests/errors/function-array-parameter-size-nested, function-array-return-size-nested), `(a key of { { 1, 2, 3 }: 4 })` (tests/errors/function-map-array-key-size) or `(the value of key 6 of { 5: { 1, 2 }, 6: { 3, 4, 5 } })` (tests/errors/function-map-array-value-size); no test covers a list of arrays. Deviation: a value list literal of enumeration items of another size is not checked there: `sz({C, A})` with a parameter `array<e_t, 3> p` and `return p.size();` gives 2, and so does `g().size()` with `return {A, B};` in a `function array<e_t, 3> g()`, where 4.8.2 asks for an error; no test covers it. An array or a list variable of another size returned by a function of such a type is the second Message with `[PSS 3.1 Section 8.3] The array value` or `The list value` (8.3 and 8.4.3; PSSGen applies the size rule of 8.3 to a list variable too; tests/errors/function-array-return-variable-size, function-array-return-list-size); a list variable of the number of elements of the array type is accepted as the expression of `return`, which no test covers. Deviation: a list variable given as an argument to a parameter of an array type is accepted with any number of elements and passed as a handle to it (20.3.2); the size rule of 8.3, which PSSGen applies to a list variable returned, is not applied to it: with `list<int> v = {1, 2}` given to an `array<int, 3>` parameter, `a.size()` is 2, and with five elements it is 5; no test covers it. An array variable given to a parameter of an array type is passed as a handle to it (20.3.2); with a size built of literals, a variable of another size stops with `[PSSRefInst] The types of a (ref array<int, 3>) and the type of pss_top.root_a.v (ref array<int, 2>) are incompatible.`, which has no location; tests/errors/function-array-parameter-size-enum covers it for an array of enumeration items, and no test for one of integers. The size of a parameter or return type may name a static constant of a package or a component, also of another package, in a constant expression, as `array<int, N>`, `array<int, N + 1>`, `array<int, 2 * M>` or `array<int, p::N>`, also passed on and as the result of another function, and with a local variable or a parameter of the function of the same name (tests/samples/7_9_Collections/arrays/test_array_constant_size). PSSGen does not evaluate such a size there. A size is built of literals when it consists only of literals; the unary operators `-`, `~` and `!`; the binary operators `+`, `-`, `*`, `/`, `%`, `>>`, `&`, `|`, `^`, `&&`, `||`, `<`, `<=`, `>`, `>=`, `==` and `!=`; `in` with an open range list or a value list literal on its right; and casts of a literal. Any other size counts as named, `1 << 2`, `2 ** 2` and `(int) (1 + 2)` among them, and a type that has an array type of a named size anywhere in it, as `list<array<int, N>>`, is treated so as a whole. Deviations: a value or a variable of any number of elements is accepted for an array type of a named size, where 4.8.2 and 8.3, with 8.4.3 for the type of a parameter and of a return expression, ask for an error: `sz({1, 2})` with `array<int, N>` and N = 3 gives 2 (os in test_array_constant_size), and an array variable of two elements given to such a parameter is passed (ru in tests/samples/7_9_Collections/arrays/test_array_constant_size_variable); the elements are held as given, so `{200, 1, 2}` given to `array<int[8], N>` reads 200 where Table 23 gives -56 (ow in test_array_constant_size). The result of a function of such a type is a list value: its index (rg in test_array_constant_size) and `size()` work, and so do `foreach` over it and passing it to a `list<int>` parameter; no test covers these but the index; `ga() == {1, 2}` is false where 8.4.2 asks for an error, and `ga().sum()` and `ga().to_list()` stop with `[] Function ga.sum is not defined.` and `[] Function ga.to_list is not defined.`; no test covers these. An array field or local variable declared as `array<T, N>` whose size names a constant, as the action field `array<int, N> a = g();` or the exec block local variable `array<int, N> a = {7, 8, 9};`, or whose size has `<<`, as the action field `array<int, 1 << 2> a;`, stops with an internal NullPointerException; an action field declared in the square form `int a[N]` has N elements. No test covers these. A parameter of an array type of integers whose size is built of literals, given a value list literal, is an array: a list method on it, such as `a.push_back(7)`, stops with `[] Function a.push_back is not defined.`, and passing it on to a `list<int>` parameter stops with `[PSSRefInst] The types of ... are incompatible.`, as for any array; no test covers these two. In a constraint, `c in a` with a value on the left that is not random, e.g. `5 in a`, constrains the elements of a `rand` array or list, so it gets no warning that it is meaningless; the solver meets it only by drawing the elements again until one of them has the value, so over wide elements the draws can run out and the solve ends in `randomize fail`, with either solver.

- **Array size that is no integer: `array<int, "ab">`, `array<int, true>`, `array<int, {2}>`, `int a["ab"]`**: 🟢 supported
  - LRM: 7.9.1, 7.9.2
  - Message: `[PSS 3.1 Section 7.9.2] <file>:<line>:<col>: The size '...' of '...' is not an integer; the size of an array is an integer constant expression: '...'` (`of the array '<name>'` for an array declared with square brackets)
  - Test: tests/errors/array-size-string, array-size-bool, array-size-list, array-size-string-field, array-size-bool-local, array-size-string-operand, tests/samples/7_9_Collections/arrays/test_array_size_operators
  - Notes: Rejected: the size of an array is its number of elements (7.9.2), written as a constant expression (7.9.1), so it is an integer; the LRM has no sentence that says so. A size built of literals and operators only is checked where the array is declared, in both syntaxes, for a field, a variable of an exec block and a function parameter or return type, whether or not the array is used (tests/errors/array-size-bool: the function is never called). The error is a size whose value is a string, a Boolean, e.g. `true` or `2 > 1`, or a value list, and a size that has no value and no integer type, e.g. `1 + "a"`. A size whose value is an integer is accepted, also `true + 1`, which is 2 (see the entry on a Boolean operand of an arithmetic operator; test_array_size_operators). The message starts with the file, line and column of the construct that holds the array (the field declaration with its qualifiers, the function parameter, ...) and quotes the size, the array and that construct on one line as the source writes them. A size that names something, `array<int, N>`, is not checked there: its value is read where the array is used, and one that is no integer stops the run there with the message of the conversion, which has no location; no test covers it. Nor is a size with a left shift `<<`, a power operator `**` or a cast of an operand that is no literal checked there. For a size of 0 or less see the entry on arrays.

- **Template array syntax `array<T,N>` with an element type that is a component, action, or flow or resource object type**: 🟢 supported
  - LRM: 7.9.2
  - Message: `[PSS 3.1 Section 7.9.2] <file>:<line>:<col>: the template array syntax cannot be used for <kind> type '<T>'; declare '<T> <name>[N]'` (`'<T> <name>[N], <name>[N]'` for several names) where a field may hold such an array; `... type '<T>'; write the reference type 'array<ref <T>,N>'` where a reference may stand; `... type '<T>'` where neither is legal
  - Test: tests/errors/template-array-modeling-element, template-array-modeling-element-names, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Rejected, as the LRM requires: an array of component instances, of action handles or of flow or resource objects is declared with the square array syntax, `sub_a subs[2]`. For a declaration with several names, `array<sub_c,2> x, y;`, the message names every one: `declare 'sub_c x[2], y[2]'` (tests/errors/template-array-modeling-element-names); when a name has a dimension or an initial value of its own, as in `array<sub_a, 2> subs[3];`, the message names no square array declaration: it names nothing to write, or the reference type where one may stand, as for a component type in a component or an action. A flow or resource object array may be a field of a flow or resource object, as the LRM allows. The message names what to write where PSS 3.1 allows it: the square array syntax for a field that holds a component array in a component (9.1.4) or an action handle array in an action (11.3.1.1), `input` or `output` with it for a flow object array in an action (9.3.4) and `lock` or `share` for a resource object array (9.4.2); the template array syntax with a reference type for a component array in any other field of a component or action, and for any kind in a procedural variable, a function parameter or return type (7.9.2, 7.10.1 a)). Elsewhere neither is legal and the message names nothing: in a field of a struct or of a flow or resource object, an action, flow or resource object array in a component, and a `rand`, `static const` or `action` field. `<kind>` is `component`, `action`, `buffer`, `stream`, `state` or `resource`. The message starts with the file, line and column of `array`; the type is resolved once every input file is read, so it may be declared after the array.

- **Multidimensional array `T a[N][M]`, of a field, a local variable, component instances or action handles**: 🔴 unsupported
  - LRM: 7.9.2, 9.1.4, 11.3.2, 20.7.2
  - Message: `[UNSUPPORTED] multidimensional array (PSS 3.1 Section 7.9.2) is not yet supported: '...'`; for component instances `[UNSUPPORTED] multidimensional component instance array (PSS 3.1 Section 9.1.4) is not yet supported: '...'`
  - Test: tests/errors/lrm31-multidim-array, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of the name and quotes the name with its dimensions, e.g. `'arr[3][4]'`. A field whose type names a component type of any input file gets the second message. An array of flow object references has a message of its own (see Flow Objects, Resources And Pools).

- **`list<T>`: initialization, assignment, `==`, `!=`, `in`, `[]`, `foreach`, `size`, `clear`, `delete`, `insert`, `pop_back`, `pop_front`, `push_back`, `push_front`, `shuffle`, `to_set`; `rand list<T>`**: 🟢 supported
  - LRM: 7.9.3, 7.9.3.4, 13.4.2
  - Test: tests/samples/7_9_Collections/lists, src/test/java/pssgen/inst/ListElementTest.java
  - Notes: On a static constant only `size` and `to_set` may be called (see the `static const` entry). The elements of a list are named `l[0]`, `l[1]`, ... in messages and `-info` lines, as array elements are, and keep that form when the list changes. A `rand` list is randomized with its action, `rand` struct or flow object: its elements are drawn and meet the constraints on them, and its size is the size it has when the solve starts, after `pre_solve`, as in Example 20 (test_list_rand_pre_solve, test_list_rand_pre_solve_assign); an element that `post_solve` or a later block adds is not drawn by that solve. A list of N elements gets the values that a `rand` array of N elements at the same place would get, for each seed and both solvers (test_list_rand_like_array, test_list_rand_like_array_propagate, and the array of tests/samples/7_9_Collections/arrays/test_array_rand_like_list with the same golden), so a `rand` list that is not empty changes the random values drawn after it. The struct elements of a `rand` list are randomized with the constraints and default constraints of their type, and a default value constraint may name an element (test_list_rand_of_struct, test_list_rand_default_element). A `rand` list in a struct field that is not `rand` is not randomized, while the constraints of the struct type still hold for it, so initial values that do not meet them end in `randomize fail` (tests/errors/rand-list-in-nonrand-struct); a `rand` list in a `rand` struct field meets constraints that its initial values do not, and a list without `rand` keeps its values also in a `rand` struct (test_list_rand_struct). A `rand` list in a buffer, stream or state object is randomized with the object, with the constraints of its type and of the action that consumes it (test_list_rand_buffer); the constraints of the producing action are not kept when the consumer's solve draws the object again, as for any `rand` field of a flow object. Lists of lists and the lists of struct elements are randomized too; a nested list is constrained through the iterator of a `foreach` constraint and read in exec code through a copy of the inner list, as a path with two indexes is unsupported (test_list_rand_nested). `unique {l}` names one attribute, which is unique by itself, and does not constrain the elements; `unique {l, m}` makes the two lists differ (test_list_rand_unique_brace); `unique l;` without braces makes the elements differ (see the `unique` entry). A `rand` list in an action is randomized again in each traversal, with the size `pre_solve` gives it there (test_list_rand_repeat).

- **`size()` of a `rand` list in a constraint, outside a `foreach` constraint on the list**: 🟢 supported
  - LRM: 7.9.3.4
  - Message: `[PSS 3.1 Section 7.9.3.4] The size of rand list '...' is not random; size() may be used in a constraint only inside a foreach constraint on '...': '...'`
  - Test: tests/errors/rand-list-size-outside-foreach, rand-list-size-default, rand-list-size-operand, rand-list-size-other-foreach
  - Notes: Rejected, as the LRM requires: random-size lists are not supported, and the size of a `rand` list is read in a constraint only within a `foreach` constraint on that list, as in Example 20 (tests/samples/7_9_Collections/lists/test_list_rand_pre_solve). Every use counts, also as an operand and in a default constraint; a `foreach` constraint on another collection does not allow it. The list may be named by a path with an index, `foreach (e : ps[0].sl) e < ps[0].sl.size();`, or through the iterator of an enclosing `foreach` constraint, `foreach (q : qs) foreach (e : q.sl) e < q.sl.size();` (tests/samples/7_9_Collections/lists/test_list_rand_size_indexed). The check applies to a list the solve randomizes: the size of a list without `rand`, of a `rand` list in a struct field that is not `rand`, and of an array, set or map may be read anywhere in a constraint (tests/samples/7_9_Collections/lists/test_list_rand_methods). The message starts with the file, line and column of the call. It is reported when the constraint is evaluated, so a use in a branch that is not taken, or in a function called from the constraint, is not reported.

- **A change to a `rand` list while it is randomized**: 🟢 supported
  - LRM: 7.9.3.4, 20.3.2
  - Message: `[PSS 3.1 Section 7.9.3.4] Rand list '...' shall not be modified while it is randomized: '...'`
  - Test: tests/errors/rand-list-changed-by-function, src/test/java/pssgen/inst/ListElementTest.java
  - Notes: The size of a `rand` list is fixed from the start of its solve, after `pre_solve`, to its end, and the solver draws the elements it registered then. A function called from a constraint gets the list as a handle (20.3.2); a call in it that adds, removes or reorders elements, or assigns the list, also with the same number of elements, gets the message, which names the list by its hierarchical name and quotes the method name, or `=` for an assignment. A change of an element value is not checked. `post_solve` and the blocks after it may change the list.

- **A method that changes a collection, used in a constraint**: 🟢 supported
  - LRM: 7.9.1
  - Message: `[PSS 3.1 Section 7.9.1] A method that modifies a collection shall not be used in a constraint: '...'`
  - Test: tests/errors/list-method-modifies-in-constraint, rand-list-method-modifies-in-constraint, set-method-modifies-in-constraint
  - Notes: 7.9.1 forbids such operators and methods in activities, constraints and covergroups; PSSGen checks the constraints. The operators that change a collection are assignments, which a constraint cannot hold; covergroups are not supported (see Coverage). Rejected, as the LRM requires, on every collection, `rand` or not: the list methods `clear`, `delete`, `insert`, `pop_back`, `pop_front`, `push_back`, `push_front` and `shuffle`, and `clear`, `delete` and `insert` of a set or map, in a member, default or in-line constraint. The message starts with the file, line and column of the call and is reported when the constraint is evaluated. A call in an activity, or in a function called from a constraint, is not checked here; in a function, a change of a list the solve randomizes gets the message of the entry above.

- **`rand` on a map or set field, or on an array or list of maps or sets**: 🟢 supported
  - LRM: 7.1, 7.9.1
  - Message: `[PSS 3.1 Section 7.1] A field of a non-randomizable type shall not be declared rand; maps and sets, and arrays and lists of them, are not randomizable (PSS 3.1 Section 7.9.1): '...'`
  - Test: tests/errors/rand-map, rand-set, rand-list-of-map
  - Notes: Rejected, as the LRM requires. The message starts with the file, line and column of the declaration and quotes it. The type is checked as written: a type named by a `typedef` is not checked. 7.1 also makes `chandle`, `float32` and `float64` non-randomizable. A `rand` field of one of these types does not get this message: `chandle` stops with the message of the `chandle` entry, a `float32` or `float64` field with the message of the floating-point types entry when it is instantiated, and a `rand` list of them is accepted until an element is created, as other lists of them are.

- **Array and list methods `join` and `str_from_chars`**: 🔴 unsupported
  - LRM: 7.9.2.2, 7.9.3.2
  - Message: `[UNSUPPORTED] array method '...' (PSS 3.1 Section 7.9.2.2) is not yet supported: '...'`, `[UNSUPPORTED] list method '...' (PSS 3.1 Section 7.9.3.2) is not yet supported: '...'`
  - Test: tests/errors/lrm30-array-method, tests/errors/lrm30-list-method
  - Notes: Reported when the call is evaluated, as for the string methods.

- **`map<K,V>`: initialization, assignment, `==`, `!=`, `[]`, `foreach`, `clear`, `delete`, `insert`, `keys`, `size`, `values`**: 🟢 supported
  - LRM: 7.9.4
  - Message: `[PSS 3.1 Section 7.9.4] A key that a map does not hold references no element: '...' with the key ...`
  - Test: tests/samples/7_9_Collections/maps, tests/issues/121, tests/errors/map-missing-key-read, map-missing-key-foreach, map-missing-key-compound-assign, map-missing-key-element-method, map-missing-key-constraint
  - Notes: Nested type parameter lists may end in `>>`, as in `map<int, list<int>>` (tests/samples/test_nested_type_close). In a map literal, `{}` and a value list literal `{1, 2}` are values of a list, set or map value type (tests/samples/test_map_nested_empty, test_map_set_literal). On a static constant only `keys`, `size` and `values` may be called. Only an index that is the whole left-hand side of an assignment `=` adds a key the map does not hold, as in `m[k] = v`. Any other use of such a key is the error under Message, which starts with the file, line and column of the path and is reported when the path is evaluated: a read in exec code, in a constraint or in a `{{...}}` reference, the collection of a `foreach`, a compound assignment `m[k] += v`, a method call or a field or part-select of the element (`m[k].push_back(v)`, `m[k].f = v`, `m[k][3:0] = v`). On a static constant the message also names the constant (see the `static const` entry).

- **`set<T>`: initialization, assignment, `==`, `!=`, `in`, `foreach`, `clear`, `delete`, `insert`, `size`, `to_list`**: 🟢 supported
  - LRM: 7.9.5
  - Test: tests/samples/7_9_Collections/sets
  - Notes: On a static constant only `size` and `to_list` may be called (see the `static const` entry).

- **Reference type `ref T` as a field or variable type**: 🔴 unsupported
  - LRM: 7.10
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitData_type(): Syntax is not yet supported: '...'`
  - Notes: `ref action`, `ref component` function parameters are supported (see Functions).

- **`null`**: 🔴 unsupported
  - LRM: 7.10
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitPrimary(): Syntax is not yet supported: '...'`

- **`typedef`**: 🔴 unsupported
  - LRM: 7.11
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: '...'`

> [!WARNING]
> **Cast to an integer type `(bit[4]) x`**: 🟡 partial
> - LRM: 7.12.1 d), 8.7.2
> - Test: tests/issues/35, tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_cast_conversion, test_cast_in_constraint, test_narrow_signed_store
> - Notes: Outside constraints a cast converts its operand as an assignment-like context does (7.12.1 d), 8.7.2): the value is truncated or extended to the bit size of the casting type by the signedness of the operand, and read as that type. So `(int[8]) 200` is -56, `(int[4]) 12` -4 and `(int[16]) 0xFFFF` -1; `(bit[4]) 4'sd12` is 12, `(int[8]) 4'sd12` and `(int) 4'sd12` -4 and `(bit[8]) 8'sh80` 128; with `int x = -4`, `(bit[65]) x` is 36893488147419103228, `(bit[4]) x` 12 and `(bit[8]) x` 252; with `int[4] y = -4`, `(bit[4]) y` is 12 and `(int[8]) y` -4 (test_cast_conversion). Its operand is evaluated once (n1 to n7 in test_cast_conversion), but in two forms, in which a call in it runs twice: an operand that is not a path or a call and whose first path or call, in the order it reads them, has no integer type, as `(int) (etick(t8) == color_e::GREEN)` with a function `etick` of an enum type (n8 in test_cast_conversion); and an operand that the cast stops on (see the entry on an integer cast of a field that is neither an integer nor a string), which is resolved again before the error is reported (no test counts it). In a constraint a cast converts the value of its operand in the same way, so each of these casts has there the value it has in exec code: `(bit[4]) 4'sd12` is 12, `(int[8]) 4'sd12` -4, `(int[8]) 200` -56 and, with `int[8] s8 = -4`, `(bit[8]) s8` 252 and `(int) s8` -4 (test_cast_in_constraint). The operand itself is evaluated on integers of unlimited size there, as the constraint is (see the entry on the bit size and signedness of an expression), and the cast takes the low bits of that value: with `bit[4] a4 = 12` and `b4 = 10`, `(bit[4]) ((a4 + b4) >> 4'h1)` is 11 in a constraint, the low 4 bits of 22 >> 1, where exec code gives 3, the operand being 6 >> 1 at `bit[4]` (the unit test TypedNodeTest.aCastOperandIsNotAtTheContextType). A cast to a signed type that is an operand of a relational or equality operator or of `in` is read by the type of that comparison, as a sized signed number is (same entry): `rand bit[8] g1; constraint g1 == (int[8]) 200;` gives 200 and `rand int[8] q; constraint q == (int[8]) 200;` -56 (g1, g2 and q in test_cast_in_constraint). A field that the result of a cast is stored into converts it as any other value (see the entry on a value stored into an integer target): `int[8] s = (int[8]) 200` holds -56 (test_narrow_signed_store).

- **Cast to `bool`**: 🔴 unsupported
  - LRM: 7.12
  - Message: `PSSGenVisitor.visitCasting_type()`: `Cast to bool_type is not yet supported: '...'`

- **Cast to an enum or other named type `(e) x`**: 🔴 unsupported
  - LRM: 7.12
  - Message: `PSSGenVisitor.visitCasting_type()`: `Cast to enum_type is not yet supported: '...'`
  - Notes: Every `(<name>) x` cast takes this path.

- **Cast to a floating-point type `(float32) x`**: 🔴 unsupported
  - LRM: 7.12.1
  - Message: `[UNSUPPORTED] cast to a floating-point type (PSS 3.1 Section 7.12.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-float-cast
  - Notes: The message starts with the file, line and column of the cast. It is reported when PSSGen builds the expression, not with the constructs of [Inputs with several unsupported constructs](#inputs-with-several-unsupported-constructs).

- **Cast to a reference type `(ref T) x`**: 🔴 unsupported
  - LRM: 7.12.1
  - Message: `[UNSUPPORTED] cast to a reference type (PSS 3.1 Section 7.12.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-cast-ref
  - Notes: The message starts with the file, line and column of the cast.

- **Cast of a string, `(int) s`, `(bit[8]) "12"`**: 🟢 supported
  - LRM: 7.12.1
  - Message: `[PSS 3.1 Section 7.12.1] a string value cannot be cast: '...'`
  - Test: tests/errors/cast-string
  - Notes: Rejected, as the LRM requires: a numeric, Boolean or enumeration value is cast only to such a type, and a reference value only to a compatible reference type (7.12.1 a)); a string value is neither. The message starts with the file, line and column of the cast. It is reported when the cast is evaluated, for a string field, a string local, a string literal and a call that returns a string. An operand that only reads a string, such as the Boolean `(int) (s == "abc")`, is legal and is not reported here (see the next entry).

- **Integer cast of a field that is neither an integer nor a string, e.g. a `bool` field, or of an expression whose first field is not an integer, e.g. `(int) (s == "abc")`**: 🔴 unsupported
  - LRM: 7.12
  - Message: `PSSCastExpression.eval()`: `Casting < PSSBoolInst > is not yet support.`
  - Test: tests/errors/cast-bool-operand
  - Notes: The class names the kind of the operand, or for an expression the kind of the first field it reads: `PSSStringInst` for `(int) (s == "abc")`.

- **Integer cast of an expression that refers to no field, e.g. `(bit[8]) (1 + 2)`**: 🔴 unsupported
  - LRM: 7.12
  - Message: `PSSCastExpression.eval()`: `Casting < PSSAddExpression > ( ... ) is not yet support.`
  - Notes: The class names the kind of the operand.

- **Annotation type `annotation a_t : base_t { ... }`, element annotation `@a_t`, `@a_t {.x = 1}`, standalone annotation `@a_t;`**: 🟢 supported
  - LRM: 7.13
  - Message: `[PSS 3.1 Section 7.13] annotation '@...' is not followed by an element in its scope`; `[PSS 3.1 Section 7.13] annotation attribute '...' of '...' shall be of plain-data type`; `[PSS 3.1 Section 7.13] the super type '...' of annotation '...' shall be an annotation type`; `[PSS 3.1 Section 7.13] annotation type '...' is not a data type`
  - Test: tests/samples/7_13_Annotation_types/test_annotation, tests/samples/7_13_Annotation_types/test_annotation_struct, tests/samples/7_13_Annotation_types/test_annotation_standalone, tests/errors/annotation-dangling, tests/errors/annotation-attr-ref-type, tests/errors/annotation-rand-attr, tests/errors/annotation-super-not-annotation, tests/errors/annotation-as-type, src/test/java/pssgen/frontend/AnnotationTest.java, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java, src/test/java/pssgen/frontend/LexerTokensTest.java
  - Notes: PSSGen recognizes no annotation type and disregards every annotation, as 7.13 lets a tool do: the output is that of the model without them. An annotation may precede an item of a package, also at the top level of a file, of a component, action, struct or annotation type, a procedural statement, an activity statement and a constraint item; a standalone annotation is an empty statement there. In procedural code `@a { x = 1; }` is an annotation and a block, as only `{` followed by `.` starts the parameters. The parameters of an annotation are not checked, neither their names nor whether their values are constant, as only recognized annotation types are checked (7.13, b) of the list after Syntax 20), and the type of an annotation need not be declared. An element annotation before the end of its scope, a `}`, the end of the file, the `else` after the branch of an if, or, when it is the whole body of a `match` choice or a `select` branch, the `[`, `(` or `default` that starts the next one, gets the first Message, which starts with the file, line and column of its `@`; of several in a row the first is named. An annotation type is declared in a package or at the top level of a file (7.13, b) of the list after Syntax 19); elsewhere it is a parse error at `annotation`, with the suffix of a reserved keyword (see Lexical Conventions). Its attributes take `static const` but not `rand` or an access modifier (Syntax 19), which are parse errors. An attribute of a reference type, or whose type name denotes no struct or enum type, e.g. an action, component, flow or resource object, an annotation type or a function, also as the element of a collection, gets the second Message, and a super type that is no annotation type the third, which start with the file, line and column of the attribute and of the super type; these names are resolved once all input files are read, so the types may be declared later, and an attribute type that is not declared is not reported. Attributes are checked only for this and are not built, so an attribute of type `chandle`, `float32` or `float64`, which are plain-data types (7.1), is accepted. A `compile assert` in an annotation type is read as in the other scopes: its condition is not evaluated, and a `compile has` in it stops the run with the message of `compile has` (see Source Organization). A data type that names an annotation type, of a field, a parameter, a return value or a local variable, also as the element, key or value of a collection, gets the last Message, which starts with the file, line and column of the type name; this name is resolved once all input files are read too, so a nearer data type of that name declared after the use is the type, and a declaration that is never used is reported. A cast to a named type gets the message of a cast to an enum type, also when the name denotes an annotation type. A template annotation type is a template type declaration (see Template Types); a `compile if` in an annotation type is reported with the other `compile if` forms (see Source Organization). `extend annotation` is rejected with the other `extend` forms (PSS 3.1 Section 17.2.1 allows it). An annotation in a covergroup, an override block or a monitor is reported with that construct, which is rejected as a whole.

## Operators And Expressions

- **Assignment `=`, `+=`, `-=`, `|=`**: 🟢 supported
  - LRM: 8.3
  - Test: tests/samples/test_repeat_count

- **Operator precedence and associativity**: 🟢 supported
  - LRM: 8.4.1
  - Test: tests/samples/8_4_1_Operator_precedence_and_associativity/test_precedence, test_associativity, test_constraint, test_in_collection, tests/issues/62
  - Notes: For the supported operators, in procedural code and in constraints. `**` and the reduction operators are unsupported (see their entries), so their rows of the table have no test; `?:` is in tests/issues/129. `&` in a constraint is unsupported too (`PSSExpression.deduceDomain()`: `PSSBitwiseAndExpression.deduceDomain() is not implemented`). An operator of a lower precedence after the collection of `in` takes the result of `in`: `4 in values || false` is `(4 in values) || false` (test_in_collection). The PSSGen grammar gives `in` a precedence of its own, one step below `<`, `<=`, `>` and `>=`, where the LRM gives it theirs; the two differ where one of these operators or a second `in` with brackets follows the collection without parentheses: PSSGen reads `x in c < y` as `x in (c < y)` and `x in c in [r]` as `x in (c in [r])` (no test covers it).

- **`+ - * / %`**: 🟢 supported
  - LRM: 8.5.1
  - Message: `[PSS 3.1 Section 8.5.1] division by zero: ...`, `[PSS 3.1 Section 8.5.1] modulus by zero: ...`
  - Test: tests/samples/test_native_functions
  - Notes: `/` is in tests/samples/test_aggregate_function_parameters, `%` in tests/samples/test_continue. A zero right operand is the error under Message, as the LRM requires (tests/errors/division-by-zero, modulus-by-zero). `/` truncates toward zero and `%` takes the sign of the first operand (tests/samples/test_mod_sign).

- **Power `**`**: 🔴 unsupported
  - LRM: 8.5.1
  - Message: `PSSExpression.eval()`: `PSSBinaryExpression.eval() is not implemented`
  - Notes: In a constraint the text is `PSSBinaryExpression.deduceDomain() is not implemented`.

- **`< <= > >=`, `&&`, `||`**: 🟢 supported
  - LRM: 8.5.2, 8.5.4
  - Test: tests/samples/test_with_constraint_ops
  - Notes: `<=` and `>=` are in tests/samples/test_aggregate_function_parameters.

- **`==`, `!=` on numbers, strings, enums and collections of scalars**: 🟢 supported
  - LRM: 8.5.3
  - Message: `[PSS 3.1 Section 8.5.3] '==' compares a string only with a string: '...'` (`'!='` for `!=`)
  - Test: tests/samples/7_9_Collections/lists/test_list_operator_equality
  - Notes: A string compared with an operand of another type, e.g. `v == "one"` with `int v`, is the error under Message, as the LRM requires, in procedural code and in constraints (tests/errors/eq-number-string, eq-number-string-constraint, ne-string-number). The check runs when the comparison is evaluated, so one in a branch or body that never runs is not reported.

- **`==`, `!=` and `in` on struct values, also through arrays and lists of structs**: 🟢 supported
  - LRM: 8.5.3, 8.5.9
  - Test: tests/issues/46
  - Notes: Compared field by field.

- **`==`, `!=` on a rand array, list or struct as a whole in a constraint**: 🟢 supported
  - LRM: 8.5.3
  - Message: `[PSS 3.1 Section 8.5.3] '==' compares an array of N elements with an array of M elements: '...'` (`'!='` for `!=`)
  - Test: tests/issues/74, tests/issues/74_propagate, tests/errors/eq-array-sizes, ne-array-sizes
  - Notes: `==` gives each element of the aggregate on its left, and each field of a struct, the value that the other side has there, through nested arrays and structs, as 8.5.3 compares aggregates element by element; the other side is a literal or an aggregate, which may be rand too. `!=` is met by drawing again. Two arrays of different sizes are the error under Message, as the LRM requires ("It shall be illegal to compare two fixed-size arrays of different sizes"), in procedural code and in constraints, reported when the comparison is evaluated. A list compared with a value of another size is met by no draw and ends in `randomize fail`. With `-solver propagate`, an element that a linear constraint names too takes its value before the draws when the other side is a literal without a rand field or a plain path to an aggregate without one; with another right side, such as `src[i]` with a rand `i`, such an element is met only by drawing again, which may end in `randomize fail`. The default solver has no such limit.

- **`~`, and `|` through `|=`**: 🟢 supported
  - LRM: 8.5.5
  - Test: tests/issues/22
  - Notes: `|=` is in tests/samples/8_6_Primary_expressions/test_bit_selects.

- **Reduction `&x`, `|x`, `^x`**: 🔴 unsupported
  - LRM: 8.5.6
  - Message: `PSSGenVisitor.visitExpression()`: `unary operator '...'is not yet supported`
  - Notes: No space before `is` in the message.

- **`<<`, `>>`**: 🟢 supported
  - LRM: 8.5.7
  - Message: `PSS-ERROR: [PSS 3.1 Section 8.5.7 Shift operators] the result of a left shift by <n> bit positions is too large to be held`
  - Test: tests/issues/35, tests/issues/109, tests/issues/109_propagate, tests/errors/shift-left-amount-too-large
  - Notes: The whole amount is used, whatever its size. In a constraint, where a shift is evaluated on integers of unlimited size, `n >> 0x100000000` is 0, or -1 for a negative `n`; `n << 0x100000000` is 0 for an `n` of 0 and the error for another value, as PSSGen does not hold a result of 2**31 bits or more.

> [!WARNING]
> **Shift whose result is assigned to a wider target, e.g. `ans = src << 8` with `bit[8] src` and `bit[32] ans`**: 🟡 partial
> - LRM: 8.7.1, 8.7.2
> - Test: tests/issues/52, tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_shift_amount, test_narrow_signed_store, test_constraints_unbounded
> - Notes: Outside constraints a shift has the type of its left operand at the bit size that the assignment propagates, and the amount is self-determined (Table 22; see the entry on the bit size and signedness of an expression), so the example gives 27136 (tests/issues/52), and with `bit[8] n8 = 0xFF`, `bit[16] w = n8 << 4` is 4080, `bit[8] v = n8 << 4` 240 and `bit[8] sv = (n8 << 4) >> 4` 15, as in the LRM (w16, v8 and sv8 in test_shift_amount). A signed target `int[N]` keeps the low N bits of the result, read as a signed number: `int[8] t = src << 4` with `src` 0x6A holds -96, as in the LRM (test_narrow_signed_store). In a constraint a shift is evaluated on integers of unlimited size and keeps the bits shifted past the width of its left operand: `d == (n4 << 1)` with `bit[4] n4 = 15` gives d 30 (test_constraints_unbounded), and `(n4 << 1) == 4'hE`, which holds by Table 22, does not hold there (no test covers it).

> [!WARNING]
> **Bit size and signedness of an expression**: 🟡 partial
> - LRM: 8.7.1, 8.7.2, 8.3, 8.4, 8.4.4, 8.5.4, 7.2.1 d), 4.8.2, 4.8.3, 20.7.8
> - Test: tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_self_determined, test_domain_bounds, test_domain_bounds_propagate, test_signedness, test_example42, test_example43, test_example45, test_unsigned_compare, test_context_sizes, test_context_literals, test_collection_methods, test_slice_store, test_activity_expressions, test_statement_contexts, test_repeat_index_type, test_foreach_mixed_list, test_cast_conversion, test_enum_bool_operands, test_select_unsigned, test_literal_signedness, test_sized_signed_literals, test_constraints_unbounded, test_constraints_unbounded_propagate, test_sized_signed_unsigned_constraints, test_sized_signed_unsigned_constraints_propagate, test_signed_operand_operator_constraints, test_signed_operand_operator_constraints_propagate, test_cast_in_constraint; tests/samples/8_4_4_Operator_expression_short_circuiting/test_short_circuit; tests/issues/100, tests/issues/100_propagate, tests/issues/100_comp; tests/samples/20_3_2_Parameter_passing_semantics/test_aggregate_handle_types; tests/samples/7_5_Enumeration_types/test_enum_item_expression; tests/errors/logical-and-int-operand, logical-or-int-operand, logical-or-left-operand-error, logical-and-right-operand-error, logical-and-false-left-operand, part-select-target-bool-bound, part-select-target-bound-error, part-select-target-bound-before-source
> - Notes: Outside constraints PSSGen evaluates an expression by the types of 8.7: each operator at the type that Table 22 gives it, each operand extended to that type, by its sign when the type is signed and by zeros when it is unsigned (8.7.1), and the bit size of an assignment-like context propagated into the source (Table 23). This holds for exec blocks and functions (assignments and `op=`, local variable initializers, the conditions of `if`, `while` and `repeat while`, `repeat` counts, `foreach` collections, `match` expressions and `return`), for field and static constant initializers, default parameter values, array sizes and enum item values, for the `if` and `select` guards, `repeat` counts, `match` expressions and `select` weights of activities, and for the arguments of function calls and built-in methods, subscripts and part-select bounds evaluated there. With `bit[4] n4 = 15` the comparison `(n4 + 4'h1) == 4'h0` is true (test_self_determined); one unsigned operand makes the expression unsigned, so `-1 < 0x0`, `-1 < 'd0` and `s8 < u8` (`int[8] s8 = -1`, `bit[8] u8 = 1`) are false and `-'d12 / 3 > 0` is true (test_signedness). An unsized number has 65 bits (see the entry on sized and based numbers), so an operation of a 64-bit unsigned operand and an unsized number is evaluated at 65 bits: with `bit[64] z64 = 0`, `(z64 - 1) >> 3` is 2**62 - 1, where a 32-bit number would give 2**61 - 1 (sh in test_unsigned_compare). Examples 42, 43 and 45 of 8.7.3 have their LRM values in exec code, a function and an activity guard (test_example42, test_example43, test_example45), and so do the guard, count, selector and weight of activity statements (test_activity_expressions). The argument of a built-in method has the parameter type as its target (Table 23): with `bit[8] a8 = 200` and `b8 = 100`, `l8.push_back((a8 + b8) >> 1)` on a `list<bit[8]>` appends 22 (test_collection_methods). On a parameter the method has the element type of the parameter: `a.push_back(4'hF + 4'h1)` on a `list<int[8]>` parameter appends 16 (pq in test_aggregate_handle_types). Where the receiver has no declared type, as after a call that a package qualifies, the argument is evaluated at its own type, as the source of `a[0] = e` is there (no test covers it). The elements, keys and values of a value list or map literal with a context type have their target types too (test_context_literals), and the source of an assignment `x[m:l] = e` to a part-select has the type of the part as its target where both bounds are built of literals, paths without a part-select, an index or a call, the unary `-`, `~` and `!`, the binary `+`, `-`, `*`, `/`, `%`, `>>`, `&`, `|`, `^`, `&&`, `||`, `<`, `<=`, `>`, `>=`, `==` and `!=`, `in` over an open range list or a value list literal, and casts of literals (not `<<`, not `**` and no cast of another operand); the assignment evaluates these bounds before the type of the source is found and the source is evaluated, the msb first and as the store evaluates them, whether or not a constant was read before, and an error in such a bound stops the assignment before the source is evaluated (tests/errors/part-select-target-bound-before-source); a bound whose value is a Boolean or a string, a literal among them, stops the assignment there as it stops the store (tests/errors/part-select-target-bool-bound for a Boolean static constant), and a bound is converted to an `int` as the store converts it, so a bound above the int range is cut to its low 32 bits in this step as in the store: `x[0x1_0000_0005:0] = (a4 * b4) >> 3` on a `bit[16] x` stores 7, as `x[5:0]` does (such a bound lies outside 8.6.1 on a path narrower than 2**32 bits; the unit test PartSelectTargetTest.aBoundAboveTheIntRangeIsCut gives `xa[0x1_0000_0003:0]` on a `bit[32] xa` the type `bit[4]` as a target); with `bit[4] a4 = 12` and `b4 = 10`, `xw[7:0] = a4 + b4` stores 22, and `xp[5:0] = (a4 * b4) >> 3` on a `bit[16] xp` stores 7, 120 keeping 56 at the 6 bits of the part; with `int k7 = 7`, `xf[k7:0] = a4 + b4` stores 22, and so do `xr[p::H:0] = a4 + b4` after `hr = p::H` and `xu[p::U:0] = a4 + b4` with no read of the static constant `p::U = 7` before it; with `int k5 = 5`, `xq[k5:0] = (a4 * b4) >> 3` stores 7 (xw, xp, xf, xr, xu and xq in test_slice_store). A static constant that a bound of the target names is thereby read for the source of the same assignment: with `bit[8] xt = 255` and the static constant `p::W = 7` that no other statement reads, `xt[p::W:0] = (xt[p::W:0] + 8'hFF) >> 1` stores 127, the source having the type `bit[8]` of `xt[p::W:0] + 8'hFF` (xt), and with `bit[8] xv = 255` and the static constant `p::V = 7` not read before, `xv[p::V:0] = p::id8((xv[p::V:0] + 8'hFF) >> 1)` with a `bit[8]` parameter stores 127, the part in the argument being a `bit[8]` (xv). A source that changes a field that a bound reads gives the part the type of the value before the source, and the store reads the bound again after it; 8.6.1 with 8.2 makes the bounds constant expressions, so such an input lies outside the LRM (no test covers it). Where a bound holds a part-select, an index or a call, which only the store evaluates, or the part is invalid for the path (an msb below the lsb, a negative lsb or an msb not below the bit size of the path), the source of the assignment is evaluated at its own type: with `list<int> l7 = {7}`, `xi[l7[0]:0] = a4 + b4` stores 6, and so do `xj[7:l0[0]] = a4 + b4` with `list<int> l0 = {0}` and `xs[k[2:0]:0] = a4 + b4` with `int k = 7` (xi, xj and xs in test_slice_store; a call in a bound and an invalid part in the unit tests PartSelectTargetTest.aBoundWithAnIndexOrACallIsNone and anInvalidPartIsNone). A call of a pure function with constant arguments, which 8.2 counts as a constant expression, gives the part no known type there either, a limit. The left side of `x[m:l] op= e` is typed as a part-select in an expression (see below), not by this rule: `xo[5:0] += (a4 * b4) >> 3` on a `bit[16] xo = 0` stores 7, at the 6 bits of the part, and `xn[k5:0] += (a4 * b4) >> 3` on a `bit[16] xn = 0` stores 15, its bound reading a field, where Table 22 gives 7 (xo and xn in test_slice_store). A subscript and a part-select bound are self-determined: with `bit[1] o1 = 1`, `l3[o1 + o1]` is `l3[0]` and `x5[(o1 + o1):0]` is `x5[0:0]` (qe and re in test_constraints_unbounded). An enum item value is evaluated as the source of an assignment to `int`, which has 65 bits: `S16 = 4'hF + 4'h1` is 16 and `U = (4'h1 - 4'h2) >> 1` is 2**64 - 1 (test_enum_item_expression). The index of a procedural or an activity `repeat`, to which 20.7.6 and 11.4.1 give no type, is an `int` (test_repeat_index_type). The iterator of a `foreach` over a declared collection has the element type, and the index of a map the key type (20.7.8 c), d) 2)): over a `list<bit[4]>`, an `array<bit[4], 1>`, a `set<bit[4]>` and a `map<bit[4], bit[4]>` that hold 15, `e + 4'h1 == 4'h0` holds for the element, the value and the key, in exec code and in an activity (fl, fa4, fs, fv, fk and sub_it in test_statement_contexts). `x op= e` is `x = x op (e)` (8.3): `cn &= ((n4 + 4'h1) >> 1) | 4'h3` with `bit[4] cn = 15` gives 3, and `sl <<= n4 + 4'h1` with `bit[4] sl = 1` shifts by 0 (cs, co, cn, sl and sr in test_statement_contexts); `+=`, `-=`, `&=` and `|=` are evaluated at the larger type of `x` and `e` (Table 22), so `cw += (w8a + w8b) >> 4` with `bit[4] cw = 0`, `bit[8] w8a = 200` and `w8b = 100` gives 2, and `cg += sg4 + ug1` with `int[8] cg = 0`, `int[4] sg4 = -1` and `bit[4] ug1 = 1` gives 16, `sg4` being zero-extended (cw and cg); the source of an assignment to a bit-select is evaluated at its own type, so `xb[7] = (a4 + b4) / 4'h3` with `bit[4] a4 = 12` and `b4 = 10` stores the low bit of 2 (xb). The collection of a `foreach` that is a value list literal has no context type, and 4.8.2 asks its elements to have one self-determined type, and an error otherwise; PSSGen accepts the list, evaluates each element as a self-determined expression and converts its value to the type that Table 22 gives the operands of `in`: with `bit[8] b8 = 255`, the first iterator over `{b8 + 8'd1, -1}` is 0, where the type of the list, `bit[65]`, would give 256 (test_foreach_mixed_list; see the entry on a value stored into an integer target). A map literal in that place, for which 4.8.3 asks the same of the keys and of the values, is accepted too, and the index and the iterator hold its keys and values as given, without the 8.7 types: over `{1: -1, 2: b8}` with `bit[8] b8 = 200`, `v - 300 < 0` holds for both values (no test covers it). `&&` and `||` evaluate their right operand only when the left one does not decide the result (8.4.4): a call or a subscript on the right side is not evaluated then (test_short_circuit). A constraint evaluates them the same way with either solver, so the left operand guards a division or a subscript in the right one, `d == 0 || 10 / d > 1` or `x < 2 && l[x] == 2` (tests/issues/100, tests/issues/100_propagate, tests/issues/100_comp); the operand that is evaluated still reports its error (tests/errors/logical-or-left-operand-error, tests/errors/logical-and-right-operand-error), and a `&&` whose left operand is false in every draw fails the solve on that constraint (tests/errors/logical-and-false-left-operand). Table 10 (8.4) gives `&&` and `||` Boolean operands; a left operand whose value is an integer stops with `PSSVal.LogicalAnd()`: `PSSIntVal::LogicalAnd is not implemented` (tests/errors/logical-and-int-operand) or `PSSVal.LogicalOr()`: `PSSIntVal::LogicalOr is not implemented` (tests/errors/logical-or-int-operand). Outside constraints, the operand of a cast is evaluated once (n1 to n7 in test_cast_conversion), but in the forms that the entry on a cast to an integer type names a call in it runs twice (n8). Bit-selects and part-selects are unsigned (test_select_unsigned), and the expressions of test_context_sizes and of signed operands (test_literal_signedness, test_sized_signed_literals) have their LRM values. These expressions are evaluated on integers of unlimited size instead, as eval gives them: an enum or a Boolean operand of an arithmetic operator, which takes the item value or 1 for true, so `c + 1` is 5 for the item `GREEN = 4` and `b + 1` 2 for `bool b = true`, and an `in` whose value list holds a Boolean item (ec, eb, bin and nin in test_enum_bool_operands); an expression that reads, through a parameter or a reference of a collection type of integers, a collection that holds its values as given (see the entry on a value stored into an integer target); an element, key or value of the result of a call whose return type is a collection of integers, and `size()` and `sum()` on it, so `id(lt)[0] + id(lt)[1] == id(lt)[2]` is false for the same values held in a `list<int[8]> lt` (wid; for `size()` the unit test SelfTypeTest.aCallOfAnIntegerCollectionTypeHasNoType, and no test covers `sum()`); and an expression that holds a part-select of no known type as an operand, not as the target of `=`: one with a bound that reads a field, calls a function, holds an index, a part-select or `<<`, and one that lies outside the bit size of the path; the bounds themselves are self-determined (xn in test_slice_store for a bound that reads a field). A part-select whose bounds are built of literals and static constants has its type whether or not a constant was read before in the run: with `bit[8] xt = 255` and the constant `p::W = 7` that no other statement reads, `(xt[p::W:0] + 8'hFF) == 8'hFE` holds, the sum having 8 bits (tests/issues/107). Constraints are solved over integers of unlimited size with signed comparison: with `bit[4] n4 = 15`, `n4 + 4'h1` is 16 in a constraint, `(xa + 1) == 0x1_0000_0000` holds for `bit[32] xa = 0xFFFFFFFF`, and a subscript or a part-select bound `o1 + o1` is 2 (test_constraints_unbounded; test_constraints_unbounded_propagate with `-solver propagate`). Two kinds of operand are read by the type of the comparison they are an operand of all the same, because their type is signed and the expression itself fixes their value: a sized signed number of a negative value and a cast to a signed integer type, as an operand of a relational or equality operator, of `in` or of the `==` of a default value constraint, directly or under the binary `+`, `-`, `*`, `/`, `%`, `&`, `|` and `^`, the unary `-` and `~`, or as the left operand of a shift. Where the common type of the operands of the comparison (with the items and bounds of the range or value list of `in`, or the element type of its collection) is unsigned, such an operand has the unsigned value of its bits, as Table 22 and 8.7.1 give it, and its own value where that type is signed or one operand has no integer type: `rand bit[8] g; constraint g == 8'sh80;` gives g 128, `constraint g >= 8'shFF;` 255 and `constraint g in [8'shFE..8'shFF]; constraint g != 255;` 254, while `rand int[8] s; constraint s == 8'sh80;` gives -128 (test_sized_signed_unsigned_constraints; test_sized_signed_unsigned_constraints_propagate with `-solver propagate`; g1, g2 and q in test_cast_in_constraint for a cast). An operator on the way to such an operand has the bits of the comparison too: where the type of the comparison is unsigned and N bits wide, the result of the operator is taken modulo 2^N, which is the value Table 22 gives it at that type. With `bit[8] x = 5` and `rand bit[8] g`, `constraint g == x + 8'shFF;` gives g 4, `constraint g == -8'sh80;` 128, `constraint g == ~8'sh81;` 126 and `constraint g == -(int[8]) 200;` 56, and `rand bit[16] h; constraint h == -8'sh80;` gives h 65408 (test_signed_operand_operator_constraints; test_signed_operand_operator_constraints_propagate with `-solver propagate`). Under a comparison of a signed type the result of the operator is not wrapped: `rand int[8] q; constraint q == -8'sh80;` stops with `[OVERCONSTRAINT]`, where 8.7 gives q -128 (not covered by a test). No other operand is converted to the type of its comparison: with `int[8] s8 = -1`, `rand bit[8] g; constraint g == s8;` stops with `[OVERCONSTRAINT] 'pss_top.root_a.g' is over-constrained`, where Table 22 compares the operands as unsigned and gives g 255, and with `int[8] s8 = -4`, `rand int[8] r; constraint r == (bit[8]) s8;` stops in the same way, where Table 22 gives r -4 (not covered by a test). The values that a constraint reads but that are not part of it are given by the 8.7 types: of a field or a static constant from its initializer, and of a field that exec code or an activity sets before the constraint is solved (rc in test_narrow_signed_store); of a function that a constraint calls, whose body is exec code, its parameters being converted to their types, so the actual 300 of a `bit[8]` parameter is 44 (f2 in test_constraints_unbounded), and whose `return` is evaluated by the 8.7 types (rs); of a default parameter value (rd) and of an enum item (ru); of a sized signed number (test_sized_signed_literals); and of `size()` and `sum()`, which are `int` (m0 and m1 in test_constraints_unbounded). So are the bounds of the domain of an integer type, which 7.2.1 d) makes self-determined, and the default of a type whose domain does not include 0 (see the entries on value domains): with the `bit[8]` constants `p::C_A = 200` and `p::C_B = 100`, `rand int in [(p::C_A + p::C_B) >> 1] z` gives z 22, where integers of unlimited size give 150; a function argument, a subscript and a part-select bound in a bound are evaluated by the 8.7 types too, so the domain `[p::id8((p::C_A + p::C_B) >> 1)]` with a `bit[8]` parameter is `[22]`, and with `(4'hF + 4'h1) >> 1` being 0, `[p::T[(4'hF + 4'h1) >> 1]]` is `[p::T[0]]` and `[p::W[((4'hF + 4'h1) >> 1):0]]` is `[p::W[0:0]]` (z, x, xs and xq in test_domain_bounds). A part-select in a bound has its type when its own bounds are built of literals and names of constants (under the operators, `in` and casts of literals named above for the bounds of a part-select target), on both solvers: with `bit[16] p::W = 0x1FF` and `int p::K = 3`, the bound `p::W[p::K:0] + 4'h1` of `rand bit[8] a` is 0, the part-select being of type `bit[4]` (a in test_domain_bounds and test_domain_bounds_propagate, tests/issues/107_domain). A bound that holds, anywhere in it, a part-select with a bound of another form (a call, an index, a part-select, `<<`) is not evaluated by the 8.7 types but on integers of unlimited size, as a constraint is (no test covers it). A bound whose own type, by the rules above, is not an integer type is evaluated on integers of unlimited size as well, as eval gives it; one of the expressions named above as evaluated on integers of unlimited size gives a bound such a type, for example as the bound itself or as an operand of `+`: with a pure function `list<bit[8]> p::mk()` that returns `{200}`, the bound `p::mk()[0] + 8'd100` of `rand bit[9] y` is 300, where the 8.7 types give 44 (test_domain_bound_no_integer_type and test_domain_bound_no_integer_type_propagate).

> [!WARNING]
> **Value stored into an integer target: field, local variable and static constant initializers, assignments, function parameters and default parameters, `return`, elements of value list and map literals, map keys and set elements, bit-selects, `foreach` iterators, enum fields, `sum()` and `size()`**: 🟡 partial
> - LRM: 8.7.2, 8.7.1, 8.3, 8.4.3, 8.6.1, 8.6.2, 8.5.9, 4.8.2, 4.8.3, 7.9.2.2, 7.9.3.2, 7.9.4.2, 7.9.5.2, 7.12.1 c), 7.12.1 d), 7.5.1 c), 20.7.8 c), 11.4.3 c), 13.1.8 c), 20.2.5, 20.3.2
> - Test: tests/samples/8_7_Evaluation_rules_for_numeric_expressions/test_narrow_signed_store, test_int65_store, test_foreach_wide_elements, test_foreach_wide_elements_propagate; tests/samples/7_5_Enumeration_types/test_enum_wide_items
> - Notes: The target keeps the low bits of its width, read as a signed number when its type is signed, at every width: `int[8] a = 200` holds -56, `int[8] a = 255` -1 and `int[8] a = -129` 127 (a200, a255 and am129 in test_narrow_signed_store), `bit[4] b = 0x1F` 15 (the unit test src/test/java/pssgen/inst/PSSIntInstTest.java, "the unit test" below) and `bit[65] g = -1` 36893488147419103231 (the unit test, and g65 in test_int65_store); a value the type holds is kept. The same holds for a struct field, a local variable of an exec block, a parameter, a default parameter value and the value a function returns (`int[8]` gives -56 for 200), a `static const int[8]` initialized with 200, the elements of a `list<int[4]>` or the values of a `map<int, int[4]>` given as 15 (-1), and the result of a cast, so `int[8] s = (int[8]) 200` holds -56 (7.12.1 d)) (test_narrow_signed_store). A value list literal passed to a function parameter, or returned by a function, whose type (the type of the parameter, or the return type) is a list, an array or a map of integers, or of such collections, and contains no array type of a named size (see the entry on arrays), has the element type of that type (8.4.3, 4.8.2): `{200, 1}` passed to a `list<int[8]>` parameter or returned as a `list<int[8]>` has the element -56 (lp200 and lr200 in test_narrow_signed_store); no test covers a map literal passed so, and an array literal of another number of elements is the second Message of the entry on arrays. A collection that a function of such a type returns is assigned element by element (8.3): a `list<bit[16]>` that holds 300 returned by a function of type `list<bit[8]>` has the element 44; the unit test aReferenceOfADeclaredAggregateTypeConvertsTheElements stores a list of 65-bit elements that holds 300 into a reference of type `list<bit[8]>`, which holds 44, and no test covers the function form. Setting bit 7 of an `int[8]` that is 0 gives -128 (bit7 in test_narrow_signed_store); a part-select that is assigned is converted the same way: tests/issues/33 and 34 assign part-selects of unsigned fields, and no test covers a part-select of a signed target or a returned part-select. A map holds an integer key as a value of its key type, and a set an integer element as a value of its element type: `map<bit[4], int> m4 = {0x1F: 7, 2: 9}` has two keys and `m4[15]` is 7 (m4_size and m4_15), and `map<int[4], int> {15: 5}` and `set<int[4]> {15}` hold the key and the element -1 (ms_m1 and ss_m1 in test_narrow_signed_store). Two keys of a map literal that are one key of the key type are a key that appears twice, and the value specified last is used (4.8.3): `{0x1F: 7, 15: 9}` gives the key 15 the value 9 and `{15: 9, 0x1F: 7}` the value 7 (mc_15 and md_15 in test_narrow_signed_store). The index of a map (8.6.2), the key argument of `delete` and `insert` of a map and the element argument of `delete` of a set (7.9.4.2, 7.9.5.2) shall be of the key or element type; an integer of another integer type is converted to that type, as a function call parameter is (8.7.2 Table 23; numeric types are compatible, 7.12.1 c)): on a `map<bit[4], int>` that holds the key 15, `m[0x1F]` and `m.delete(0x1F)` reach the key 15, and on a `set<bit[4]>` that holds 15, `delete(0x1F)` removes it (the unit test). The index read `KM[0x1F]` of `static const map<bit[4], int> KM = {15: 3}` is 3 (km_1f in test_narrow_signed_store); no test calls `delete` on a `static const` map. `in` is no such context: its two sides are compared as numbers (8.5.9, 8.7.1), so `0x1F in s` is false for a `set<bit[4]> s` that holds 15, which no test covers. `sum()` and `size()` return `int` (7.9.2.2 and Table 8; 7.9.3.2, 7.9.4.2 and 7.9.5.2 for `size()`): the elements are added as integers of unlimited size and the sum is stored into an `int`, so the sum of the `bit[32]` elements 0xFFFF_FFFF and 1 is 4294967296 (sum32 in test_int65_store), where with 32 bits the LRM gives 0. Both results are signed: the sum of the `int` elements -3 and 1 is -2, also in the comparison `an.sum() < 0`, and `an.size() - 3` is -1 (sum_neg, neg_lt and size_m1 in test_int65_store). A sum of 2**64 or more wraps at 65 bits as any value stored into an `int` (see the entry on `int` without a width): the sum of the `bit[70]` elements 2**64 and 5 is -18446744073709551611 (the unit test). A `rand` field that exec code assigns holds the converted value: `rr = 200` in `post_solve` gives -56 for a `rand int[8] rr` (rr and rr_o in test_narrow_signed_store). A constraint reads the value a field that is not random holds, so `rc == ns` with `int[8] ns = 200` gives `rc` -56 (rc in test_narrow_signed_store). The solver draws a `rand` field from the domain of its type, so a drawn value needs no conversion; test_foreach_wide_elements pins that the iterator over `rand bit[70]` and `rand bit[65]` arrays holds drawn values of 2**64 or more, and test_foreach_wide_elements_propagate the same for the `rand bit[70]` array with `-solver propagate`. The iterator of a `foreach` is the element of the collection (20.7.8 c), 11.4.3 c), 13.1.8 c)) and has its value: over a `list<int[4]>` given as `{15, 8}` it is -1 and then -8 in exec code (it_0 and it_1), in an activity (w of sub_n) and in a constraint (cf0 and cf1) (test_narrow_signed_store). 7.5.1 c) limits the item values only when a base type is specified, so an enum field holds the item it is given, also an item of 2**64 or more (test_enum_wide_items) and an item below -2**64 (no test covers it). A collection variable given to a parameter of a collection type is passed as a handle to the instance in the caller (20.3.2), so nothing converts its elements, and it is an error when an integer element, key or value type of the variable differs in its width or signedness from that of the parameter (see the entry on aggregates passed by handle). A value list literal in the same place is converted: `sum8({300, 5})` with a `list<int[8]>` parameter returns 49, and so does `sum8(l8)` with `list<int[8]> l8 = {300, 5}`, which holds 44 and 5 (hv and hs in tests/samples/20_3_2_Parameter_passing_semantics/test_aggregate_handle_types). An expression that reads a parameter of an array type of a named size given a value list literal is evaluated without the 8.7 types, so `a[0] + a[1]` is not cut to the bit size of the element type (see the entry on the bit size and signedness of an expression; the unit test SelfTypeTest.anAggregateParameterIsTypedWhereItsReferentHoldsItsType, which no sample covers). Deviations: the elements of a value list literal that is the collection of a `foreach`, which has no context type, are not checked to have one self-determined type, where 4.8.2 asks for an error; the iterator holds each element as PSSGen evaluates it, so over `{8'sh01, 300}` it is 1 and then 300 (test_foreach_wide_elements). These literals of elements of more than one type also hold their values as written where they are nested: an iterator that is itself a collection, and a parameter declared with `type` given a value list or map literal, hold the elements, keys and values as written, and so do the collections that `to_set()`, `to_list()`, `keys()` and `values()` return for them: over `{{8'sd1, 300}}` the set of the iterator sums to 301, over `{{8'sd2: 8'sd3, 300: 400}}` its keys sum to 302 and its values to 403, and `to_set()` of a `type` parameter given `{8'sd1, 300}` sums to 301 (ts, ks, vs and gs in test_foreach_wide_elements; no test covers `to_list()` of such a collection). A value list literal passed to a parameter of a `set` type, or returned as one, holds the values as written and keeps duplicates: `{200, 1, 200}` passed to a `set<int[8]>` parameter has three elements and holds 200, where 4.8.2 and 8.7.2 give the two elements -56 and 1; no test covers it. The same holds for a map whose key or value type is not an integer type and for a collection that contains a set, given a literal as a parameter or returned: `{"a": 200}` given to a `map<string, int[8]>` parameter or returned as one holds 200 where the map literal row of Table 23 gives -56, and `{{200, 1, 200}}` given to a `list<set<int[8]>>` parameter holds a set of three elements, 200 among them, where 4.8.2 and Table 23 give a set of the two elements -56 and 1; no test covers these. A value list literal given to a parameter of an array type of a named size, as `array<int[8], N>`, or of a collection type that contains one, as `list<array<int[8], N>>`, or returned as one, holds its elements as given, as such a size is not evaluated (see the entry on arrays): `{200, 1, 2}` given to an `array<int[8], N>` parameter holds 200 where Table 23 gives -56 (ow in tests/samples/7_9_Collections/arrays/test_array_constant_size); no test covers the other forms. A `rand` enum field cannot take an item of 2**64 or more: `rand sz_e er; constraint { er == sz_e::D65; }` with `D65 = 65'h1_0000_0000_0000_0000` stops with `[OVERCONSTRAINT] 'pss_top.root_a.er' is over-constrained`, which no test covers. PSSGen accepts a parameter declared with `type` in a function with a body, where 20.2.5 provides generic parameters for functions built into implementations; Table 23 makes the actual parameter of a generic parameter self-determined, so the parameter holds the value it is given, of whatever type, as the LRM gives: a `type x` parameter given a `bit[70]` element of 2**68 + 5 holds it (test_foreach_wide_elements). The value that is stored is the value of the expression as PSSGen evaluates it (see the entries on a cast to an integer type and on the bit size and signedness of an expression), and `int` has 65 bits (see the entry on `int` without a width).

- **Conditional `c ? a : b`**: 🟢 supported
  - LRM: 8.5.8
  - Message: `PSS-ERROR: [PSS 3.1 Section 8.5.8] <file>:<line>:<col>: the condition 'c' of a conditional operator shall be of type bool`
  - Test: tests/issues/129, tests/issues/129_constraint, tests/issues/129_propagate, tests/errors/conditional-condition-not-bool
  - Notes: In procedural code, initializers, function arguments, constraints and the bounds of a domain, nested (`a ? x : b ? y : z`) and with operands of any type that has a value, e.g. strings. The operand that is not chosen is not evaluated, so `n == 0 ? 0 : 10 / n` divides by no zero. Outside constraints the condition is evaluated at its own type and the chosen operand at the type of the context (Table 22): `bit[16] w = c ? 8'd200 + 8'd100 : 8'd1` gives 300. A condition that is not of type `bool`, e.g. an integer, stops with the error under Message. That the second and third operands are of the same type is not checked. In a constraint a conditional operand is evaluated on the values drawn (`x == (r > 3 ? 6 : 2)`); a conditional that is the constraint itself (`c ? y == 1 : y == 2`) is the constraint of the chosen operand when the condition reads no rand field, and with a rand field in the condition it is checked on the values drawn and met by drawing again. It is not accepted in `{{...}}`, which takes no operator (see the entry on mustache expressions).

- **`x in [a, b..c]` and `x in collection`**: 🟢 supported
  - LRM: 8.5.9
  - Message: `[PSS 3.1 Section 8.5.9] The right-hand side of 'in' shall be [open_range_list] or a collection: '...'`
  - Test: tests/issues/20
  - Notes: A right-hand side that is neither `[...]` nor a collection, e.g. `s in "abc"` or `v in 5`, is the error under Message, as the LRM requires, in procedural code and in constraints (tests/errors/in-scalar-rhs, in-scalar-rhs-proc, in-int-rhs). The check runs when the expression is evaluated, so an `in` in a branch or body that never runs is not reported.

- **Array slice `x in arr[a..b]`, `arr[a..]`, `arr[..b]`**: 🔴 unsupported
  - LRM: 8.5.9
  - Message: `[UNSUPPORTED] array slice (PSS 3.1 Section 8.5.9) is not yet supported: '...'`
  - Test: tests/errors/lrm31-array-slice
  - Notes: On an array or a list that is the collection of `in`, also in a constraint and also where an operator of a lower precedence follows, as in `x in arr[a..b] && c`. Reported when the expression is evaluated, with the file, line and column of the collection; an `in` in code that is never evaluated (a branch or body that never runs, the initializer of a field of a type that is never instantiated) is not reported. `x in arr[i]` is an index (tests/samples/7_9_Collections/arrays/test_array_operator_in). The slice of `unique arr[a..b];` without braces is supported (see the `unique` entry); a slice in the braces of `unique { ... }`, which PSS 3.1 does not allow (13.1.10.1), is the error of the sub-string entry.

> [!WARNING]
> **Unqualified enum item on the left of `in`**: 🟡 partial
> - LRM: 8.5.9
> - Message: `[PSS 3.1 Section 8.5.9] The left-hand side of 'in' shall not be an unqualified enum item: '...'`
> - Test: tests/issues/47
> - Notes: Rejected, as the LRM requires, also in parentheses `(ITEM) in ...` (tests/errors/in-lhs-paren); `e::ITEM in ...` is accepted. The check runs when the expression is evaluated, so an `in` in a branch or body that never runs is not reported.

- **Operators other than `==`, `!=`, `in` on strings**: 🔴 unsupported
  - LRM: 8.5
  - Message: `PSSVal.Add()`: `PSSStringVal::Add is not implemented`
  - Notes: The LRM defines no other string operator, so the input is illegal. Each operator names its own method (`Sub`, `Mul`, `GreaterEqual`, ...); as a constraint, e.g. `s > "a"`, the message is `PSSDomain.reduceDomainGreaterThan()`: `PSSStringDomain::reduceDomainGreaterThan is not implemented`.

- **Bit-select and part-select, read and assigned**: 🟢 supported
  - LRM: 8.6.1
  - Test: tests/issues/32, tests/issues/97, tests/errors/part-select-bool-bound, tests/errors/part-select-target-bool-bound, tests/errors/part-select-bool-bound-constraint, tests/errors/part-select-string-bound, tests/errors/bit-select-bool-index, tests/errors/bit-select-out-of-bounds, tests/errors/bit-select-negative-index, tests/errors/bit-select-out-of-bounds-assign, tests/errors/bit-select-out-of-bounds-constraint, tests/errors/part-select-out-of-bounds, tests/errors/part-select-out-of-bounds-assign, tests/errors/part-select-out-of-bounds-constraint
  - Message: `PSS-ERROR: [PSS 3.1 Section 8.6.1] <file>:<line>:<col>: A bit-select accesses an out-of-bounds bit index: 'v[4]' with the index 4; the field has the bits 0 to 3` (a part-select: `A part-select accesses an out-of-bounds bit index: 'v[5:2]' with the bits 5 to 2; ...`); `PSS-ERROR: [PSS 3.1 Section 8.6.1] <file>:<line>:<col>: The bound 'p::B' of the part-select 'x[p::B:0]' is not an integer` (a bit-select: `The index 'f' of the bit-select 'x[f]' is not an integer`)
  - Notes: A select that names a bit the integer type of the field does not have (an index below 0, or one that is not below the width) is illegal and stops with this error, when it is read, assigned, printed by `{{...}}` or used in a constraint. In a constraint the index may be a rand field: the solver then gives it a value that names a bit (`w[i] == 1` leaves `i` 0 to 3 for a `bit[4] w`), and the error is reported when no value does. Part-select assignment is in tests/issues/33, bit-selects in tests/samples/8_6_Primary_expressions/test_bit_selects. A bound of a part-select or an index of a bit-select whose value is no integer, such as a Boolean or a string, has no bit position to name and stops with the second message: `x[(p::B):0]` with `static const bool B = true` (tests/errors/part-select-bool-bound), also as the target of an assignment and in a constraint, where it stops the run and no other draw is made. The index of a bit-select "may be any integer expression" (8.6.1); for the bounds of a part-select the LRM has no such sentence and compares them. The message comes when the select is evaluated, not when the model is read, and starts with the file, line and column of the select; it names the bound and the select without the parentheses and white space of the source.

- **Bit-select and part-select of a rand field in a constraint**: 🟢 supported
  - LRM: 8.6.1
  - Test: tests/issues/76, tests/issues/76_propagate
  - Notes: A comparison (`==`, `!=`, `<`, `<=`, `>`, `>=`, `in`) with a bit-select or part-select of a rand field on its left constrains the selected bits only, and the other bits of the field stay random: with `rand bit[8] v`, `v[7:4] == 3` leaves `v` the values 48 to 63. The field is drawn with such bits by both solvers, also when it is in a flow object, when several constraints select bits of it (`f[63:20] == 0; f[7:0] == 0; f[19:8] != 1`) and when other constraints give it a range (`p[11:0] == 0; p >= 0x80000000; p < 0x80010000`). The selected bits are read as an unsigned number of the two's complement form of the field, so `negative[7:6] == 3` leaves an `int[8]` field -64 to -1. `-info` shows them after the domain of the field: `{0..255} [7:4] in {3}`. A select in another place (`3 == v[7:4]`, `v[7:4] + 1 == 4`, an operand of `&&` or `||`) is not used to draw the field: such a constraint is checked on the values drawn and met by drawing again.

- **Indexing arrays, lists and maps, also on call results `m.values()[0]`**: 🟢 supported
  - LRM: 8.6.2
  - Test: tests/samples/test_function_chaining

- **More than one index on a path element, `ll[0][1]`**: 🔴 unsupported
  - LRM: 8.6.2
  - Message: `[UNSUPPORTED] more than one index on a path element (PSS 3.1 Section 8.6.2) is not yet supported: '...'`
  - Test: tests/errors/lrm30-multi-index
  - Notes: The message starts with the file, line and column of the element. This includes an element of a collection of collections and of a multidimensional array. In `foreach (e : ll[1][i])` the last bracket group, a plain identifier, is the index identifier of the `foreach`, so the collection `ll[1]` has one index (tests/samples/test_foreach_indexed_collection).

- **Sub-string `s[a..b]`, `s[a..]`, `s[..b]`**: 🔴 unsupported
  - LRM: 7.6.2, 8.6.3
  - Message: `[UNSUPPORTED] string slice (PSS 3.1 Section 8.6.3) is not yet supported: '...'`; `[PSS 3.1 Section 8.6.3] a slice '[a..b]' applies only to a string, or to an array or list as the collection of 'in' or the operand of 'unique': '...'`; `[PSS 3.1 Section 7.6.2] a slice '[a..b]' shall not be the target of an assignment: '...'`
  - Test: tests/errors/lrm30-string-slice, tests/errors/slice-not-string, slice-not-string-untaken-branch, slice-not-string-uncalled-function, slice-not-string-untraversed-action, tests/errors/slice-assign-target, tests/issues/137
  - Notes: The parser cannot tell a sub-string from an array slice, so the type of the sliced path decides when the expression is evaluated: a string gives the first message, an array or list as the collection of `in` the array slice entry, and anything else, such as `y = arr[1..2];` or a slice of an integer, the error. A slice that ends the operand of `unique` without braces gets none of these: it selects the elements of that constraint, and an operand that is not an array or a list, a string included, gets the error of the `unique` entry. Each message starts with the file, line and column of the path; a slice in a template reference `{{...}}` has none. The error is reported where the slice is written, also in code that is never evaluated (a branch that is not taken, a function that is not called, an action that is not traversed), when the sliced path is one name and a declaration around it shows the type: a local variable declared before the slice in a block around it, a parameter of the function around it, or a field that the action, struct or component around it declares itself, of type `int`, `bit`, `bool`, `map` or `set`, or an array or list that is not the collection of `in` (tests/errors/slice-not-string-untaken-branch, slice-not-string-uncalled-function, slice-not-string-untraversed-action). Any other slice in code that is never evaluated is not reported: a path of more than one name, a name of a `string` or of a type named by an identifier, an inherited field, the iterator or index of a `foreach` or `repeat`, and a name in an activity (tests/issues/137). A slice that does not end a reference path is the error wherever it is written, without regard to the type: before a `.` (`s[0..1].x`), on the object of a method call, and in the path of a `bind`, of `unique { ... }`, of a `default` constraint or of a `parallel` or `sequence` constraint (PSS 3.1 B.19). So is a slice on the left-hand side of an assignment, `s[a..b] = ...`, with the third message. `s[i]` with one expression is an index (see `{{s[0]}}` on a string field).

## Components And Actions

- **Built-in attribute `uid` of an action, a component, or a flow or resource object, e.g. `comp.uid`, `h.uid`**: 🔴 unsupported
  - LRM: 9
  - Message: `[UNSUPPORTED] built-in attribute uid (PSS 3.1 Section 9) is not yet supported: '...'`
  - Test: tests/errors/lrm31-uid, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Reported when the path is evaluated, with the file, line and column of the path; a path in a template reference `{{...}}` has none. Only the qualified form `x.uid`, also `this.uid`, is reported; a bare `uid` is an undefined name (`[PSSMemberPathElemExpression] uid is not defined.`). `uid` is no keyword: a field named `uid` is read as any other field, and like any field of an action handle it is an undefined name before the handle is traversed; `.uid` on a struct, which is no modeling element, is an undefined name (`[PSSMemberPathElemExpression] ... is not defined.`). A path in code that is never evaluated is not reported.

- **Components, component instances, `C::name` type references**: 🟢 supported
  - LRM: 9.1.3, 9.1.4
  - Test: tests/samples/test_pss3.1_example143_name_resolution_inside_with_constraint_block

- **`pss_top.<field>` and `pss_top.<sub>.<field>` read from any action or function**: 🟢 supported
  - LRM: 7.9.3, 9.1.4.1
  - Test: tests/samples/9_1_4_Component_instantiation/test_pss_top_field_paths, src/test/java/pssgen/inst/PSSScopeTest.java
  - Notes: A field of the root component, or of a component instantiated in it, read by its absolute path, as the LRM's own example in 7.9.3 does (`foo_list3 = pss_top.foo_list1;`). It works in every member kind (field initializer, member and in-line constraint, activity condition, exec block, template, package and component function), also in the actions of a component that is never instantiated, when the root component is named `pss_top`. `pss_top` is no keyword: a field or local named `pss_top` comes first (tests/samples/test_local_named_pss_top). A static constant of the root component is also read as `pss_top.<name>`, as through any instance of its component (see the `static const` entry); its qualified name is `pss_top::<name>`.

> [!WARNING]
> **Assigning or modifying a component field after construction, e.g. `pss_top.<field> = ...`, `pss_top.<list>.push_back(...)`**: 🟡 partial
> - LRM: 9.1.4.1, 9.1.6
> - Message: `[PSS 3.1 Section 9.1.4.1 (e)] The component field '<path>' is not declared mutable and shall not be modified after the component tree is constructed (PSS 3.1 Section 9.1.6): '...'`
> - Test: tests/samples/9_1_4_Component_instantiation/test_pss_top_field_paths, tests/samples/9_1_6_Mutable_component_attributes/test_init_writes, tests/errors/non-mutable-write, tests/errors/non-mutable-write-path, tests/errors/non-mutable-write-method, src/test/java/pssgen/inst/MutableWriteTest.java
> - Notes: A write to a field that is not `mutable` after construction: error, as the LRM requires: "Component data fields are considered immutable once construction of the component tree is complete. Actions can read the value of these fields, but cannot modify their value. Fields declared as mutable are an exception and may be modified after the construction of the component tree" (9.1.4.1 e)). The tree is constructed once the `init_down` and `init_up` blocks of all its components have run (9.1.4.1 d), 20.1.3), so these blocks, and the functions they call, write any component data field, also one of another component of the tree, as the `init_up` block of `pss_top` does in Example 280; the `init_down` and `init_up` blocks of the elements of an array of components are not run. After that a field declared `mutable` is written in the solve exec blocks and the functions they call (see the next entry); a write to a field without `mutable` gets the Message, which names the declared field by its path from the root component, e.g. `pss_top.sub.k` or `pss_top.t[1].k` for a component array, and quotes the write. The check is made where the write is evaluated, so it covers every assignment form and every method that changes a collection (see the `static const` entry), through `comp`, through the path `pss_top.<field>`, by the field's name in a component function and through an aggregate function parameter, which is passed by handle, on the field and on an element or a field of it at any depth; a write from a target template is reported while the templates are expanded, after the output file is opened. A static constant keeps its own message (see the `static const` entry). The fields of an action, also those of the root action written as `pss_top.root_a.<field>`, the fields of a flow or resource object, locals, a local copy of a component field and the value a function returns are no component data and are not checked. Reading a map element with a key the map does not hold is the error of the `map` entry, not a write. The PSSGen extension is a write through the path `pss_top.<field>`, which the LRM uses only to read a root component field, in its example in 7.9.3; the value written persists, and the actions solved later read it. See README, PSSGen extensions.

- **`mutable` component data field, e.g. `mutable int total_sum;`, `mutable list<int> used_comps;`**: 🟢 supported
  - LRM: 9.1.6
  - Message: `[PSS 3.1 Section 9.1.6] <file>:<line>:<col>: The mutable qualifier is not applied to a component instance field: '...'`; `[PSS 3.1 Section 9.1.6] A mutable component field is not modified from a target exec block: '...'`
  - Test: tests/samples/9_1_6_Mutable_component_attributes/test_example55, tests/errors/lrm31-mutable-component-field, tests/errors/mutable-write-from-target, tests/errors/mutable-write-from-target-method, tests/errors/mutable-write-from-target-aggregate, src/test/java/pssgen/inst/MutableWriteTest.java
  - Notes: A mutable field is written in the solve exec blocks, `init_down`, `init_up`, `pre_solve` and `post_solve`, and in the functions they call, through `comp`, by its path `pss_top.<field>` or by its name in a component function; the value persists, and the actions solved later read it. Writing it from a target exec block, directly or through the functions it calls, gets the second Message, which quotes the write. In PSSGen such a write is in a function or a collection method that a mustache of a target template calls, as procedural target exec blocks are not supported; it is reported while the templates are expanded, after the output file is opened, so the run leaves the output file empty or incomplete. Every assignment form counts, and every method that changes a collection (see the `static const` entry), on the field, on an element or a field of it at any depth, as the qualifier propagates to the parts of an aggregate (rule a)), and through an aggregate function parameter, which is passed by handle. A field whose type is a component type, also a component array, gets the first Message, which starts with the file, line and column of the declaration, at its access modifier when it has one; the type is resolved once every input file is read, so it may be declared after the field. The fields of a component are mutable only by their own qualifier (rule b)). A declaration takes one qualifier (Syntax 27), so `mutable instance ref` is a parse error; a component reference field, to which rule c) applies, is not supported (see Data Types). Solve-time exec blocks are evaluated one at a time, which gives the atomicity the section requires.

- **A non-static field of a component read in a struct type declared in the component**: 🟢 supported
  - LRM: 9.1.4.1
  - Message: `[PSSMemberPathElemExpression] ... is not defined; a struct type declared in component '...' shall not reference its non-static member '...' (PSS 3.1 Section 9.1.4.1 g))`
  - Test: tests/errors/struct-component-field
  - Notes: Rejected, as the LRM requires (9.1.4.1 g)), with the message of an undefined name that also names the rule. It is reported when the struct is solved. A static const of the component is read as usual.

> [!WARNING]
> **`pss_top.root_a.<field>` and `pss_top.root_a.<handle>.<field>`, read and assigned**: 🟡 partial
> - LRM: 18.3, 9.1.6
> - Test: tests/samples/9_1_4_Component_instantiation/test_pss_top_root_a_paths, src/test/java/pssgen/inst/PSSScopeTest.java
> - Notes: PSSGen extension: the LRM has no absolute path to an action instance. A write to such a field is not checked for `mutable` (9.1.6), which applies to component data fields only, and is not reported. A field of the root action, or of a sub-action handle of it, in every member kind of any action and in package functions; exempt from the 18.3 check of #49 (see "A name in an action that is a field of an action traversing it"). See README, PSSGen extensions.

- **`comp` of an action, `this`**: 🟢 supported
  - LRM: 9.1.5, 11.3.1.1 f), 13.4.5
  - Test: tests/samples/test_this, tests/samples/test_comp_context, tests/samples/11_3_1_Action_traversal_statement/test_comp_context_random (and the other test_comp_context_* tests there), tests/errors/comp-pre-solve-ran-once, src/test/java/pssgen/inst/PSSComponentRefInstTest.java, src/test/java/pssgen/inst/ComponentFilterTest.java, src/test/java/pssgen/expr/PSSPathReadsTest.java
  - Notes: The component context of a traversed action is drawn uniformly from the instances of its component type, the elements of component arrays included, in the subtree of the context of the action that traverses it, that context included; the root action runs on the root component instance. The instances are taken in declaration order, the elements of an array in index order, so a seed gives the same choice on every run. With one instance, or none, no random value is drawn for comp, also when a constraint involves comp. With one instance, comp is that instance; with none, it is the instance the next entry names. Each traversal draws anew, also each traversal of one action handle. The instances are put in a uniform random order when the traversal starts, and the first is the context, so field initializers and pre_solve read it, also as a reference value (`comp == pss_top.s1`); this is an interpretation, as the LRM assigns comp in the solve (9.1.5, 13.4.5) and runs pre_solve before random values are selected (11.3.1.1 b)). During a solve the context does not change, with either solver: a field read through comp is a constant there. A constraint that reads comp and no random field of the action, as `comp.tag > 1`, `comp in [...]`, an in-line `with { g.comp == comp; }` or the domain of a field that is not random, as `bit[8] in [comp.t..] f = 7`, whose bound is no constant expression (7.2.1, 8.2) and which PSSGen accepts and checks (tests/samples/11_3_1_Action_traversal_statement/test_comp_context_domain_bound), is decided for each instance once, before any field is drawn, and leaves out the instances that do not meet it. A constraint that also reads a field the solve may draw, wherever it is, as in `comp.tag in [lo..hi]` or `comp.f(x) == 4`, or through a method of a random collection, as in `ra.sum() == comp.tag` or `comp.tag in rl.to_set()`, is solved with the context instead (tests/samples/11_3_1_Action_traversal_statement/test_comp_context_drawn_operand, test_comp_context_collection_method). Such a field is a random field of the action, of a flow object it references, or of an action not traversed yet; a field of an action traversed earlier is a value. The producer and the consumer of a flow object draw their contexts independently, and the solve of a consumer that a `bind` names, or whose producer is inferred, draws the object's random fields again without the producer's constraints, so a constraint of the producer that ties such a field to its comp is not kept when the two contexts differ. Every constraint that PSSGen cannot show to decide on comp alone is solved with the context too: one with a part other than literals, operators, casts, `in`, ranges, reference paths and function calls (for example an aggregate literal or a slice), and one whose evaluation with some instance fails. Such a constraint is never lost; one that fails with the context costs the retries of that context. A function called in a constraint that decides on comp alone is evaluated with every instance, also with instances that never become the context, so the side effects of a function, such as a write to a mutable field, happen for each instance. When the solve fails with the context, because the constraints leave a field no value or the solver runs out of retries, the next instance of the order becomes the context and the solve starts again. An instance with which the constraints can be met here means one with which the solver finds the values within its retries. So such a context is never replaced, and pre_solve, post_solve and the exec blocks read the same instance whenever the first instance of the order is one; the context is a uniform choice among the instances with which the constraints can be met; and the choice of comp adds no difference between the solvers: with each instance the solve is the one the solver runs with that instance alone, e.g. `v == comp.tag + 14; (v & 1) == 0;` (tests/samples/11_3_1_Action_traversal_statement/test_comp_context_narrowed and test_comp_context_narrowed_propagate). The field initializers and pre_solve run once per traversal, with the first instance of the order. What they read through comp, the fields they write and their writes through comp to mutable component fields stay when that instance is left out, so a model can fail although another instance alone would meet it; the error then ends with `; pre_solve and the field initializers ran once, with <instance>, and read comp` (tests/errors/comp-pre-solve-ran-once). An error that the evaluation of a constraint raises with an instance as the context, as a division by zero (8.5.1) or an index out of range, ends the run; it is not a failure of the solve, and the next instance is not tried. A guard written as a constraint of its own avoids it: with `constraint comp.d != 0; constraint 10 / comp.d > 1;` the first constraint decides on comp alone and leaves out the instances whose `d` is 0 before the second is solved. So does a guard in the same constraint, as `&&` and `||` leave out the operand that the left one decides (8.4.4): `comp.d != 0 && 10 / comp.d > 1` (tests/issues/100_comp). An instance that only the check of the values drawn rejects uses all the retries of the solver before the next instance is tried, so such a traversal takes longer. When no instance is left, the run stops with one error that names the comp, the instances and, unless the constraints on comp alone left none, the failure of the last instance tried: `[OVERCONSTRAINT] '...' is over-constrained; the candidates are ...; the solve fails with each candidate, last with ...: ...`, or `[RANDOMIZE] randomize fail: no values found with any candidate of '...'; ...` when that failure was the retry limit (tests/errors/comp-no-candidate-solves, tests/errors/comp-constraints-exclude-all). An inferred action draws from the subtree of the context of the action whose activity it completes: an interpretation, as the LRM binds inferred actions through pools (13.4.5, 14.2), which PSSGen does not support. The type matches exactly, since component inheritance is not supported. With `-info`, a traversal with two or more instances writes `comp of '<C>::<action>': <instance> of <N> instances of '<C>' under '<context>'`, the first instance of the order; `comp of '<C>::<action>': <instance> (...)`, with the reason, when an instance is left out and the next one is taken; and, when a constraint decides on comp alone, `comp domain: { ... }`, the instances it leaves. When the subtree has no instance of the type, see the next entry. `this` is a reserved keyword (LRM 4.4) and cannot name a field (tests/errors/lrm30-this-declared).

> [!WARNING]
> **An action of a component type that has no instance in the subtree it is traversed in**: 🟡 partial
> - LRM: 9.1.5, 9.1.5.1, 11.3.1.1 f)
> - Test: tests/samples/11_3_1_Action_traversal_statement/test_comp_context_single_candidate, tests/samples/9_1_4_Component_instantiation/test_pss_top_field_paths, tests/errors/comp-fallback-constrained
> - Notes: PSSGen extension; the LRM makes the traversal illegal ("Only actions defined in the scope of instantiated components can legally participate in a scenario", 9.1.5; 9.1.5.1). The action runs on the first instance of its type that a walk of the component fields from the root finds, in declaration order, a walk that does not enter component arrays (tests/samples/11_3_1_Action_traversal_statement/test_comp_context_fallback_array); when it finds none, on the first array element of the type in the tree, in declaration and index order; and on the root component instance when the tree has no instance of the type, so components can serve as namespaces of actions. No random value is drawn and no message is written. An unqualified call of a component function in the action runs on that instance. A constraint on its `comp` sees only that instance; one that excludes it stops with `[OVERCONSTRAINT] '...' is over-constrained; the subtree of '...' has no instance of '...' (PSS 3.1 Section 9.1.5.1), and comp is '...'`. See README, PSSGen extensions.

- **`instance` component reference field, e.g. `instance ref sub_c r;`**: 🔴 unsupported
  - LRM: 9.1.5.3
  - Message: `[UNSUPPORTED] instance-qualified component reference field (PSS 3.1 Section 9.1.5.3) is not yet supported: '...'`
  - Test: tests/errors/lrm31-instance-ref
  - Notes: The message starts with the file, line and column of the declaration, at its access modifier when it has one. A component reference field without `instance` is a data field (7.10.1).

- **Integer field with a value domain in a component, e.g. `bit[4] in [1..2] x;`, `bit[8] in [2, 4] x;`**: 🔴 unsupported
  - LRM: 9.1
  - Message: `PSSModel.addConstraint()`: `PSSComponentModel::addConstraint is not implemented`
  - Test: tests/errors/domain-single-value-component
  - Notes: A package-level `const` field with a domain stops the same way, naming its scope's class.

- **Atomic actions with `exec body`; compound actions with `activity`; rand fields; root action from `-root`**: 🟢 supported
  - LRM: 9.2.3.1, 9.2.3.2
  - Test: tests/samples/test_demo

> [!WARNING]
> **Compound action that also has an `exec body`**: 🟡 partial
> - LRM: 9.2.1
> - Test: tests/samples/test_demo
> - Notes: Accepted and not reported, although the LRM forbids it: the body's output comes before the output of the activity (`main_a` of the test). See README, Known limitations.

- **`override action` in a component**: 🔴 unsupported
  - LRM: 9.2.2
  - Message: `[UNSUPPORTED] override action declaration (PSS 3.1 Section 9.2.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-override-action
  - Notes: The message starts with the file, line and column of `override`. An override action needs a base component (rule a)), whose base type `: base` is reported with it (see Type Inheritance, Extension And Overrides). Outside a component `override action` is a parse error; the `override` block keeps its own message.

- **`abstract action`**: 🔴 unsupported
  - LRM: 9.2.3.3
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitAbstract_action_declaration(): Syntax is not yet supported: '...'`
  - Test: tests/errors/inheritance
  - Notes: An abstract action is only usable as a base type, and inheritance is not supported.

> [!WARNING]
> **Two fields with the same name in one type, flow-object and resource-object references included**: 🟡 partial
> - LRM: 4.2, 18.3
> - Message: `[PSS 3.1 Section 4.2] '...' is declared more than once in '...'`
> - Test: tests/issues/48, tests/errors/duplicate-flow-ref
> - Notes: Rejected, as the LRM requires. A resource-object reference is a resource claim, which is reported before its name is checked (see Flow Objects, Resources And Pools).

## Template Types

- **Template type declaration `struct s_t <...> { }` (also of an action, a component, an annotation type, or a flow or resource object), template type instantiation `s_t<...>`**: 🔴 unsupported
  - LRM: 10.2, 10.4
  - Message: `[UNSUPPORTED] template type declaration (PSS 3.1 Section 10.2) is not yet supported: '...'`, `[UNSUPPORTED] template type instantiation (PSS 3.1 Section 10.4) is not yet supported: '...'`
  - Test: tests/errors/lrm31-template-type, tests/errors/annotation-template, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message of a declaration starts with the file, line and column of the declaration and quotes all of it; that of an instantiation starts at the name of the type and quotes the name with its parameter values, e.g. `'s_t<8>'`, also for `<>` without values; for a qualified name such as `p::s_t<8>` it starts at the element that carries the values, `'s_t<8>'`. The collection types `array`, `list`, `map` and `set` are no template types. A template `abstract action` gets the message of `abstract action`, a template `monitor` that of `monitor`, and an instantiation in a base type `: b<...>` that of the base type.

- **Template type parameter of the type category `numeric` or `monitor`, `struct s_t <numeric N> { }`**: 🔴 unsupported
  - LRM: 10.3.2
  - Message: `[UNSUPPORTED] type category numeric (PSS 3.1 Section 10.3.2) is not yet supported: 'numeric'`, `[UNSUPPORTED] type category monitor (PSS 3.1 Section 10.3.2) is not yet supported: 'monitor'`
  - Test: tests/errors/lrm31-numeric-category, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of the category and replaces that of the template type declaration, as it names the construct more closely; each such parameter of the list is reported. That a `numeric` parameter takes no type restriction `: T` is not checked separately.

## Activities

- **Labeled activity statements `L: { ... }`, `L: sequence { ... }`, `L: do A;`**: 🟢 supported
  - LRM: 11.2.1, 11.3.1.1, 11.8.2
  - Message: `[PSS 3.1 Section 11.3.1.1] a traversal of an action handle shall not be labeled; a label names the action of a 'do' traversal: '...'`; `[PSS 3.1 Section 11.8.2] the label '...' is used twice in one named sub-activity: '...'`; `[PSS 3.1 Section 11.8.2] the label '...' is the name of an action handle of action '...': '...'`
  - Test: tests/errors/activity-label-handle-traversal, tests/errors/activity-label-duplicate, tests/errors/activity-label-field, tests/errors/activity-label-super, tests/samples/test_activity_label_data_field, tests/samples/test_activity_empty_stmt
  - Notes: A label changes nothing in the scenario; a path through it is not supported (see the entries on the action handle that a label names and on hierarchical references using a named sub-activity). The errors are those of the LRM: a label on the traversal of a handle, `L: a;` (11.3.1.1, only the `do` form takes one), a label used twice in one named sub-activity, the nearest labeled statement around it, also when an unlabeled statement such as an `if` stands between (Example 122), and a label at the top level of the activity that is the name of an action handle that is a field of the action, which shares that scope, as a path `L.x` from the action's scope would name both (11.8.2, Example 123). Labels shall not conflict with local variable names, including named action handles; a data field of the action is neither, so a label may have its name (`n: repeat (n) {...}`, where `n` is the field). Each message starts with the file, line and column of the label. A labeled `super;` is a `[SYNTAX]` error, as `super;` shall not be labeled (11.6, B.9). `L: ;` at the top level of an `activity` body is accepted (see the empty statement entry), and its label is checked as the others are; PSS 2.0 allowed a label before any statement there, and the other forms of that, e.g. `L: bind ...;` or a second label, are `[SYNTAX]` errors.

> [!WARNING]
> **`do T`, handle traversal `h;`, `with { ... }`**: 🟡 partial
> - LRM: 11.3.1
> - Test: tests/samples/test_demo
> - Notes: Each traversal of a handle selects new values (tests/samples/test_handle_retraverse). A handle traversed more than once in one sequential, parallel or schedule scope (11.3.1.1 c)) is not reported.

- **In-line constraint without a `;` after it: `do A with {...}`, `do A with x == 1;`**: 🟢 supported
  - LRM: 11.3.1, B.9
  - Test: tests/samples/test_inline_with_terminator
  - Notes: The in-line constraint ends with its constraint set, a block or a single constraint with its own `;`. A further `;` is accepted as part of the traversal (`do A with {...};`, `do A with { };`, `do A with x == 1;;`), also between an `if` body and its `else` (`if (c) do A with {...}; else ...`, `if (c) h with {...}; else ...`). The same holds before the next choice of a `match` (`match (e) { [1]: do A with {...}; default: ... }`). Both forms are an extension that is not reported: PSS 3.1 reads the `;` as an empty statement (activity_stmt of B.9), which ends the `if` or stands between two choices, so it rejects them as it rejects `if (c) {...}; else` (tests/errors/activity-empty-stmt-before-else) and a `;` between two `match` choices (tests/errors/activity-empty-stmt-between-match-choices).

- **Action handle named by the label of a `do` traversal, `L: do A; ... L.x`**: 🔴 unsupported
  - LRM: 11.3.1.1
  - Message: `[UNSUPPORTED] action handle named by the label of a do traversal (PSS 3.1 Section 11.3.1.1) is not yet supported: '...'`
  - Test: tests/errors/activity-label-handle-reference, tests/errors/activity-label-handle-constraint, tests/samples/test_activity_label_hidden_by_field
  - Notes: A path whose first name is such a label, in an activity, a constraint or an exec block of the action, or in an in-line constraint of a traversal in its activity. A field, local or iterator of that name comes first, as name resolution finds it, also a field of the traversed action in an in-line constraint (13.1.4): the label is looked up only where the name names nothing else, in place of the message of an undefined name. So the path is reported when it is evaluated, and not in a branch that is not taken. The labels of every nesting level count: `M.x` outside `L` in `L: { M: do A; }`, where only `L.M.x` names the handle (11.8.3), gets this message too. The message starts with the file, line and column of the path; a path in a template reference `{{...}}` has none. `L: do A;` itself is supported.

- **Action attribute initialization `do A {.a = 1}`, `h {.a = 1}`, `A h {.a = 1};`**: 🔴 unsupported
  - LRM: 11.3.1.2
  - Message: `[UNSUPPORTED] action attribute initialization (PSS 3.1 Section 11.3.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-action-initializer, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: On a traversal of an action type or of a handle, and on the declaration of a handle in the action body; a handle declared in an activity is reported as an activity statement (`[UNSUPPORTED] PSSGenVisitor.visitActivity_stmt(): Syntax is not yet supported: '...'`). The message starts with the file, line and column of the `{` of the list and quotes the list, e.g. `'{.a=3}'`.

- **Traversal of an action handle array: whole `a_arr;`, by index `a_arr[1];`, through a `foreach` iterator**: 🔴 unsupported
  - LRM: 11.3.2
  - Message: `[UNSUPPORTED] action handle array traversal (PSS 3.1 Section 11.3.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-handle-array-traversal, tests/errors/lrm31-handle-array-traversal-element, tests/errors/lrm31-handle-array-traversal-foreach, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of the handle and quotes the traversal statement. Whether a handle names an array is known only when the traversal is evaluated, so every form is reported then, and not in a branch that is not taken. A handle with an index gets the message also when it names no array. An array of action handles that is declared and not traversed is accepted.

> [!WARNING]
> **A field of a traversed action handle read by a later activity expression, e.g. `h; repeat (h.n) ...`**: 🟡 partial
> - LRM: 13.4.8
> - Test: tests/samples/test_handle_field_in_activity
> - Notes: Reads the handle's solved values, post_solve updates included. A handle traversed again, in a loop or a later block, is randomized anew with the in-line constraints of that traversal only, and a later read gets the most recent values, also after another handle is read first (tests/samples/test_handle_retraverse, tests/samples/test_handle_retraverse_read). A read before the first traversal, or while a sub-action up to the handle waits for a flow object that a later `bind`, or the output or inferred action its input gets once the activity is evaluated, supplies, is reported as `[PSSMemberPathElemExpression] ... is not defined.`

> [!WARNING]
> **A `foreach`, `repeat`, `if`, `match` or `select` expression after traversals of the same activity**: 🟡 partial
> - LRM: 11.3.1, 13.4.8
> - Test: tests/samples/test_activity_reads_flow_object, tests/issues/17
> - Notes: The sub-actions recorded in front of the statement are solved before its expression is evaluated, so it reads what their solve and exec blocks gave the flow objects they reference (e.g. `c.i.n` after `p; c; bind p.o c.i;`). An expression that is a literal, e.g. `repeat (3)` or a weight `[10]`, solves nothing, and a `select` without guards or weights solves nothing either. The sub-actions are solved only up to the first one that still has an unbound flow object, which a `bind` further on binds, or which reads an output or gets an inferred action once the activity is evaluated: an expression behind it reads values as they were before it, e.g. no iteration of `repeat (c.i.v)` behind a `do cons_a` whose producer is inferred. An action inferred for a sub-action is traversed right in front of it, behind the sub-actions solved this way, so the output is in solve order. See README, Known limitations.

- **`parallel`**: 🔴 unsupported
  - LRM: 11.3.4
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitActivity_parallel_stmt(): Syntax is not yet supported: '...'`

- **`schedule`**: 🟢 supported
  - LRM: 11.3.5, 9.3.1.1
  - Message: `[PSS 3.1 Section 11.3.5] no order of the schedule lets '...', '...' each start after the actions in front of it in its sub-activity and after the action whose output it inputs`
  - Test: tests/samples/test_demo, tests/issues/75, tests/errors/schedule-no-legal-order
  - Notes: The sub-activities are evaluated in an order that is drawn. An action that inputs a buffer object is traversed after the action of the statement that outputs the object, as 9.3.1.1 e) requires, whether the `bind` statement is in front of the `schedule` or after it: the actions of one sub-activity keep their order, and those of different sub-activities are interleaved when that is needed (`schedule { {pa; ca;} {pb; cb;} }` with `ca` reading `pb` and `cb` reading `pa` is traversed as `pa`, `pb`, `ca`, `cb` or with the two producers or the two consumers the other way round). Without such an input the order is the one drawn. An activity expression in a sub-activity that reads a field of an action (`if (p.o.v < 16)`) has the actions in front of it traversed where it is evaluated, so an action among them that inputs the output of an action of a sub-activity evaluated later is traversed before that one. A schedule without a legal order is the error under Message, which starts with the file, line and column of the statement.

- **`atomic` block**: 🔴 unsupported
  - LRM: 11.3.7
  - Message: `[UNSUPPORTED] atomic block (PSS 3.1 Section 11.3.7) is not yet supported: '...'`
  - Test: tests/errors/lrm30-atomic
  - Notes: The message starts with the file, line and column of `atomic`.

- **`repeat (n)`, `repeat (i : n)`**: 🟢 supported
  - LRM: 11.4.1
  - Message: `[PSS 3.1 Section 11.4.1.1] the count '...' of the repeat is ...; it shall be a non-negative integer`
  - Test: tests/samples/test_repeat_count, tests/errors/activity-repeat-negative-count, activity-repeat-negative-sized-count
  - Notes: A count of 0 runs the body no time; a negative count is an error (11.4.1.1 a)). The message starts with the file, line and column of the count.

- **`repeat ... while (c);`**: 🟢 supported
  - LRM: 11.4.2
  - Message: `[PSS 3.1 Section 11.4.2] the condition '...' of an activity repeat-while shall be of type bool`
  - Test: tests/samples/11_4_2_Repeat_while/test_repeat_while, tests/issues/69, tests/errors/activity-repeat-while-int
  - Notes: The body is evaluated, then the condition, and the body again as long as the condition is true. The sub-actions that the body recorded are solved before the condition is evaluated (see the entry on an expression after traversals of the same activity), so `repeat { h; } while (h.v != 3);` reads the `v` that the traversal of `h` in the body has just given. A condition that is not bool, e.g. `while (1)`, is the error under Message, reported after the first evaluation of the body. PSSGen sets no limit on the number of iterations: a condition that stays true never ends the run.

- **`foreach` over a collection, with or without an index**: 🟢 supported
  - LRM: 11.4.3
  - Test: tests/samples/test_reference_path_resolution

- **`select` with weights and guards**: 🟢 supported
  - LRM: 11.4.4
  - Message: `[PSS 3.1 Section 11.4.4.1] <file>:<line>:<col>: every guard condition of the select is false; a select shall have an enabled branch`, `... the weights of the enabled branches of the select add up to 0; no branch can be chosen`, `... a branch of the select has the weight <n>; a weight is a non-negative integer value`
  - Test: tests/samples/test_demo, tests/samples/test_select_weight_zero, tests/errors/activity-select-no-enabled-branch, tests/errors/activity-select-weights-zero, tests/errors/activity-select-negative-weight, tests/errors/activity-select-weights-too-large
  - Notes: A branch is enabled when it has no guard or its guard is true (11.4.4.1 b)); the weight of a branch whose guard is false is not evaluated. A weight is a non-negative integer, and a branch of weight 0 is never chosen (11.4.4.1 d)). A `select` that has no branch to choose when it is evaluated is the error under Message, at the location of the `select`: every guard is false (11.4.4.1 f)), the weights of the enabled branches add up to 0, or an enabled branch has a negative weight. The choice is drawn from a 32-bit signed range, so enabled weights that add up to more than 2147483647 are an `[UNSUPPORTED]` PSS-ERROR. A bare `;` between the braces of a `select` is a redundant semicolon and is ignored, so `select { {...}; {...}; }` has two branches; a `;` with a guard or a weight (`(c): ;`, `[10]: ;`) is an empty branch. A `select` left with fewer than two branches is a `[PSS 3.1 Section 11.4.4]` PSS-ERROR (tests/errors/activity-select-one-branch-after-empty-stmt).

- **`if` / `else`**: 🟢 supported
  - LRM: 11.4.5
  - Message: `[PSS 3.1 Section 11.4.5] the condition '...' of an activity if shall be of type bool`
  - Test: tests/samples/test_demo
  - Notes: A condition that is not bool, e.g. `if (1)`, is the error under Message when the `if` is reached.

- **`match`**: 🟢 supported
  - LRM: 11.4.6
  - Test: tests/samples/test_match

- **`replicate`**: 🔴 unsupported
  - LRM: 11.5.1
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitActivity_replicate_stmt(): Syntax is not yet supported: '...'`

- **`super;` in an activity**: 🔴 unsupported
  - LRM: 11.6
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitActivity_super_stmt(): Syntax is not yet supported: '...'`
  - Notes: A labeled `super;` is a `[SYNTAX]` error (tests/errors/activity-label-super): the statement shall not be labeled (11.6).

- **`symbol` declaration**: 🔴 unsupported
  - LRM: 11.7
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitSymbol_declaration(): Syntax is not yet supported: '...'`

- **Symbol call**: 🔴 unsupported
  - LRM: 11.7
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitSymbol_call(): Syntax is not yet supported: '...'`

- **Action handle or data field declared in an activity; `constraint` statement or scheduling constraint in an activity**: 🔴 unsupported
  - LRM: 11.2, 13.2
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitActivity_stmt(): Syntax is not yet supported: '...'`
  - Test: tests/errors/activity-handle-declaration

- **Empty statement `;` in an activity (e.g. `do A with {...};;`, `if (...) {...};`, `repeat (n) ;`)**: 🟢 supported
  - LRM: 11.2
  - Test: tests/samples/test_activity_empty_stmt, tests/samples/test_activity_empty_stmt_schedule, tests/samples/test_activity_empty_stmt_select, tests/errors/activity-select-one-branch-after-empty-stmt, tests/issues/18, tests/issues/23, tests/issues/51
  - Notes: A redundant `;` is ignored where it only separates statements: in an activity body, a sequence block, a `schedule` and between the branches of a `select`, so the scenario of a seed is the same with and without it. As the statement of an `if`, `else`, `repeat`, `foreach` or `match` choice it is an empty body, and a `select` branch with a guard or a weight (`(c): ;`, `[10]: ;`) is an empty branch that traverses nothing when chosen. A `select` left with fewer than two branches is a PSS-ERROR (tests/errors/activity-select-one-branch-after-empty-stmt). As the grammar has it, a `;` stays a `[SYNTAX]` error between an `if` body and its `else` (`if (c) {...}; else {...}`, tests/errors/activity-empty-stmt-before-else), between two `match` choices (tests/errors/activity-empty-stmt-between-match-choices) and after a label inside a block (`{ L: ; }`, tests/errors/activity-empty-stmt-labeled-in-block). A label before `;` is accepted only at the top level of an `activity` body (`L: ;`), and `replicate (n) ;` stays a `[SYNTAX]` error because `replicate` takes a labeled statement.

- **Hierarchical reference using a named sub-activity, `L: { M: do A; } ... L.M.x`**: 🔴 unsupported
  - LRM: 11.8.3
  - Message: `[UNSUPPORTED] hierarchical reference using a named sub-activity (PSS 3.1 Section 11.8.3) is not yet supported: '...'`
  - Test: tests/errors/activity-label-sub-activity-reference
  - Notes: A path whose first name is the label of an activity statement other than a `do` traversal, at any nesting level, is reported where name resolution finds nothing else, as the label of a `do` traversal is (see the entry on the action handle that a label names). The message starts with the file, line and column of the path; a path in a template reference `{{...}}` has none. A path that reaches the sub-activity through an action handle, `b.L.M.x`, gets the message of an undefined name, `[PSSMemberPathElemExpression] b.L is not defined.`

> [!WARNING]
> **`bind` of buffer objects, `bind a.o b.i;`, `bind a.o {b.i, c.i};`**: 🟡 partial
> - LRM: 11.9, 9.3.1.1, 13.4.3
> - Message: `[PSS 3.1 Section 9.3.1.1] a buffer object shall be the output of exactly one action: the bind makes '...' and '...' one object: '...'`; `[PSS 3.1 Section 11.9.1] reference fields that are bound shall be of the same object type: '...' is of type '...' and '...' of type '...': '...'`; `[PSS 3.1 Section 9.3.1.1] the execution of an action that inputs a buffer shall not begin until the action that outputs it completes: '...', whose input '...' is the object of the output '...' of '...', is traversed before that action: '...'`; `[UNSUPPORTED] bind that moves '...', a reference of an action already solved, to another flow object (PSS 3.1 Section 11.9) is not yet supported: '...'`; `[UNSUPPORTED] a solve of a flow object under the constraints of every action that inputs it (PSS 3.1 Section 13.4.3) is not yet supported: after the solve of '...' the flow object of '...' has values on which this constraint of '...' is false: '...'`, or `... has values on which this constraint of '...' cannot be evaluated (...): '...'`; after the failure of a solve, `...; the solve of '...' also applies these constraints of the actions solved before on its flow objects (PSS 3.1 Section 13.4.3): '...' of '...', ...`
> - Test: tests/samples/test_hello_world, tests/samples/11_9_Explicitly_binding_flow_objects/test_two_binds_one_object, test_bind_list, test_two_binds_same_handle, test_bind_merge_objects, test_bind_inputs_after_read, test_bind_inputs_retry, test_bind_inputs_producer_first, test_bind_untaken_branch, test_bind_consumers_with_last, test_bind_consumers_last_solve, test_bind_consumers_last_solve_propagate, tests/samples/14_1_Implicit_binding_and_action_inferences/test_bind_inputs_inferred; tests/errors/flow-bind-two-producers, flow-bind-two-producers-merge, flow-bind-different-types, flow-bind-different-types-list, flow-bind-input-output-joined, flow-bind-after-solve, flow-bind-after-solve-two-producers, flow-bind-after-solve-input-output, flow-default-second-bind, flow-default-join-overconstraint, flow-consumer-constraint-bind, flow-consumer-constraint-own-field, flow-consumer-constraint-eval-error, flow-consumer-constraint-propagate, flow-consumer-constraint-post-solve, flow-producer-constraint-consumer, domain-bound-flow-consumer, bind-producer-after-consumer, equality-producer-after-consumer; tests/issues/106, 106_propagate; src/test/java/pssgen/solver/FlowConsumersTest.java
> - Notes: The references that `bind` statements connect refer to one object: two `bind` statements that name one reference make one object of the references of both, and a list in braces binds each of its references to the first one. A `bind` that names references of two objects that earlier `bind` statements made makes them one object (test_bind_merge_objects). Two outputs on one object are an error when the `bind` that makes them one object is evaluated, also behind an activity statement that reads a value (tests/errors/flow-bind-after-solve-two-producers); the message starts with the file, line and column of that `bind` and names first the output already on the object of the earliest reference the `bind` lists whose object has an output, and when none has one, the outputs in the order the `bind` lists them (tests/errors/flow-bind-two-producers, flow-bind-two-producers-merge). References of different flow object types are an error when the `bind` is evaluated (11.9.1 a)), for each reference of a list as well; the object type has to be the same one, so a type derived from the other is the error too (tests/errors/flow-bind-different-types, flow-bind-different-types-list). An object that `bind` statements make of inputs only gets its producer as an unbound input does (see the entry on the inferred producer action, test_bind_inputs_inferred). PSSGen deviates where a `bind` binds an input to an output of an action handle that no traversal statement reaches, or that is traversed only in a `select` or `if` branch that is not taken: by 14.1 a) and 9.3.1.1 d) the object then has no producing action in the scenario, but PSSGen counts the input as bound to that output and infers no action for it. The consumer is solved where it is traversed, the first on the object, and its solve gives the values of the object (test_bind_untaken_branch). A producer that is traversed after an action that inputs its object is an error when the producer is reached, as the consumer has begun before the producer completes (9.3.1.1 e); tests/errors/bind-producer-after-consumer, and equality-producer-after-consumer for references that an equality constraint binds); a `schedule` statement orders the two instead (see its entry), and a later traversal of the producer's handle in a loop, which outputs the object again, is not an error. An equality constraint between two references binds them as a `bind` does (see its entry). The traversals of one action handle count as one producer, so a handle traversed twice outputs one object (a handle traversed more than once in one scope is not reported, see the entry on handle traversal). PSSGen solves the object once with each action that refers to it through a reference that `bind` statements name, in the order of their solves: the producer and each consumer randomize the object again in their own solve, with the defaults of every reference to it, their own constraints and the constraints kept for the actions solved before them on the object (13.4.3; tests/issues/106, 106_propagate, test_bind_consumers_last_solve, test_bind_consumers_last_solve_propagate), so the `post_solve` of the producer and of each consumer reads the values of its own solve, and a template prints the values of the last solve; an input that no `bind` names and that reads the object reads those values unchanged (see the entry on an input that reads an available output). PSSGen deviates from 13.4.3 and Annex E b) 2) ii, which require that the constraints of every action connected to the object hold on it together: a solve does not look ahead to the constraints of the actions solved after it, so the values it gives the fields outside the object can leave a later solve without values although the constraints of all the actions have a common solution. A producer with `rand bit[8] x; constraint o.v == x;` draws `x` before a consumer with `constraint i.v > 100;` is solved, and that consumer's solve fails when `x` is 100 or less; write such a constraint on the action solved first, as in the `with` block of the traversal of the producer. A solve that finds no values under these constraints stops the run with its own failure, `[OVERCONSTRAINT]` or `randomize fail`, or with the error that the evaluation of one of them meets, as a division by zero, followed by the `; the solve of '...' also applies these constraints` text under Message, which quotes each constraint kept with its action (tests/errors/flow-consumer-constraint-bind, flow-consumer-constraint-own-field, flow-consumer-constraint-eval-error, flow-consumer-constraint-propagate, flow-producer-constraint-consumer); that text follows every such failure of a solve that applies kept constraints, also when its own constraints alone leave no values. The value domain of a field of an action is among the constraints kept, its bounds at their own types (see the entry on value domains of ranges); the text quotes the domain as a constraint, such as `'lim>=i.v-50'` for `bit[8] in [i.v - 8'd50..] lim` (tests/errors/domain-bound-flow-consumer). The constraints kept for an action are those that its solve applied, the member constraints of its type and those of the `with` block of its traversal, each at the top level, that read attributes of the object of one of its inputs or outputs and otherwise only static constants and scalar instances of the action itself, its scalar fields and the scalar members and elements of its struct and array fields, through paths that call no function or method and index no map or set; the paths may have indexes and bit- or part-selects. Each field of the action that such a path starts from is read whole with the values that the solve of the action gave it, also when its `exec post_solve` writes it afterwards, so an index that the `post_solve` changes is read with the value of the solve; each traversal of a handle traversed more than once is kept with the values of its own solve. As the traversals of one handle refer to one object, a producer and a consumer traversed in a loop meet the constraints kept for their earlier traversals: a constraint that ties an attribute to a random field of the action, as `o.v == x`, gives that attribute and that field the values of the first traversal in every later one (tests/issues/106). When the scenario is complete, before the output is written, PSSGen also checks the constraints kept for each consumer whose solve is not the last one on the object, on the values the object has then, which the output prints and which an exec block, as the `post_solve` of a later action, may have written. When one is false, or cannot be evaluated, the run stops with the `[UNSUPPORTED] a solve of a flow object under the constraints of every action that inputs it` message under Message, which starts with the file, line and column of that constraint, names the action whose solve last gave the object its values, and quotes the constraint (tests/errors/flow-consumer-constraint-post-solve). The constraints kept for the producer are not checked there, as its `post_solve` may give the attributes of its output the values that the consumers read. A constraint that reads the object through two inputs of an action is kept once, and the message of the check names the first input. These are neither applied by a later solve nor checked, and a run that completes can print values on which they are false: a constraint that also reads anything else, as a field of another action, such as one of the action that traverses it (`this.f` in the `with` block), a field of the component, an attribute of another flow object, a struct or collection field of the action read as a whole rather than through a scalar member or element, or an element of a list, map or set field of the action; a constraint that indexes a map or a set, also a map attribute of the object (`i.m[k]`), as a map has an element only for a key it holds; a constraint that reads a static constant that the solve of the action did not read, as its initializer gives it its value when it is first read; a constraint that calls a function or a method, such as `size()`; a constraint with the `**` operator, or with an aggregate or map literal operand, such as `i.arr == {1, 2, 3}`; and an `if`, `foreach` or `unique` constraint, also one under which a constraint reads the object. Default value constraints are not checked: the defaults through every reference to the object are compared when the references are made one object, and each solve of the object applies them (13.1.11 h), see the entry on default constraints on the attributes of a flow object). An activity statement that reads a value solves the sub-actions in front of it (see the entry on default constraints on the attributes of a flow object), so a `bind` behind it can name references of solved actions: it attaches a reference that refers to no object yet to their object, which the solve of that reference's action then randomizes again, but a `bind` that would move a reference of a solved action from its object onto another one stops with `[UNSUPPORTED]` at the `bind`, and the message names the reference that moves. The consumers of an object that `bind` statements make of inputs only wait for its producer until the activity is evaluated, so the statement does not solve them, and a `bind` behind it that makes their objects one moves none of their references (test_bind_inputs_after_read); a `bind` of one of them to the output of a traversal in front of them gives the object its producer before they are reached, so they are solved there (test_bind_inputs_producer_first). The stop is met where an equality constraint between two outputs of an action (see the entry on `==` between two flow object references) gives each traversal of its handle an object of its own: a `bind` that names the handle behind a statement that solved the traversals makes their objects one (tests/errors/flow-bind-after-solve). A `bind` that also makes two outputs, or an input and an output of one action, one object gives that 9.3.1.1 error instead, the same as written in front of the statement (tests/errors/flow-bind-after-solve-two-producers, flow-bind-after-solve-input-output). The stop does not depend on whether any action has constraints or defaults: the solve of that action took the values of the object the reference leaves, the values of the object that is kept were not solved with the constraints and defaults of that action, and PSSGen does not check them against those values. To avoid it, write the `bind` in front of the statement that reads a value. A model whose consumers' constraints and defaults contradict stops with `[OVERCONSTRAINT]` in the solve that meets them (tests/errors/flow-default-join-overconstraint; see the entry on default constraints on the attributes of a flow object). A `bind` that names an input or output of the action whose activity holds it is a hierarchical bind (see its entry).

- **Hierarchical flow object binding, a `bind` of an input or output of the compound action itself**: 🔴 unsupported
  - LRM: 11.10
  - Message: `[UNSUPPORTED] hierarchical flow object binding (PSS 3.1 Section 11.10) is not yet supported: '...'`; `[PSS 3.1 Section 11.10] the compound action's input/output shall be the first argument to the bind statement: '...' is not: '...'`; `[PSS 3.1 Section 11.10] no other sub-action in the compound action's activity may have an input explicitly hierarchically bound to the compound action's buffer output object: the bind binds input '...' to output '...': '...'`; `[PSS 3.1 Section 11.10] no sub-action in the compound action's activity may have an output that is explicitly hierarchically bound to the compound action's input object: the bind binds output '...' to input '...': '...'`
  - Test: tests/errors/flow-hierarchical-bind, flow-hierarchical-bind-not-first, flow-hierarchical-bind-input-to-output, flow-hierarchical-bind-mirror, flow-hierarchical-bind-two, flow-hierarchical-bind-two-compound-refs, flow-hierarchical-bind-input-output, flow-hierarchical-bind-not-first-moved, flow-hierarchical-bind-not-first-moved-twice, flow-hierarchical-bind-output-consumer, flow-hierarchical-bind-output-consumer-twice, flow-default-hierarchical-bind
  - Notes: Delegation of the compound's input or output to a sub-action is not implemented. The two forms that 11.10 forbids, the compound's reference not written first and a sub-action reference of the other direction, are reported with their rule; every other form, two inputs or two outputs of the compound included (tests/errors/flow-hierarchical-bind-two-compound-refs), is reported as unsupported; a `bind` that makes an input and an output of one action one object, those of the compound included, is the 9.3.1.1 f) error and stops at that `bind` (tests/errors/flow-hierarchical-bind-input-output; see the entry on a `bind` of the buffer output of an action to its own input). A later `bind` that names a reference on the object a hierarchical `bind` made joins it as any `bind` does: a reference of any traversal of the compound is not taken for one of a solved action, and an output of any traversal of the compound is not taken for a second producer of the object, so the message is the one of the hierarchical `bind` (tests/errors/flow-hierarchical-bind-not-first-moved, flow-hierarchical-bind-not-first-moved-twice, flow-hierarchical-bind-output-consumer, flow-hierarchical-bind-output-consumer-twice), unless that later `bind` itself breaks 9.3.1.1 or moves a reference of a solved sub-action, which stops the run first (see the entry on `bind` of buffer objects). The message starts with the file, line and column of `bind`, and only the first such `bind` of an activity is reported (tests/errors/flow-hierarchical-bind-two). It is given after the evaluation of the compound's activity, once the default constraints of the references its `bind` statements make one object are compared, so a contradiction between the defaults through the compound's reference and the sub-action's (Example 159) is reported first (tests/errors/flow-default-hierarchical-bind).

## Flow Objects, Resources And Pools

- **`buffer` objects, `input` / `output`, constraints on buffer fields**: 🟢 supported
  - LRM: 9.3.1, 9.3.4
  - Test: tests/samples/test_buffer_constraint

- **A `bind` of the buffer output of an action to its own input, `bind x.o x.i;`**: 🟢 supported
  - LRM: 9.3.1.1
  - Message: `[PSS 3.1 Section 9.3.1.1] an action may not have the same buffer object as both an input and an output: the bind makes '...' and '...' of '...' one object: '...'`
  - Test: tests/errors/buffer-input-output-same-object, tests/errors/flow-bind-input-output-joined, tests/errors/flow-bind-after-solve-input-output, tests/errors/flow-hierarchical-bind-input-output
  - Notes: Rejected, as the LRM requires (9.3.1.1 f)), when the bind is evaluated. The message starts with the file, line and column of `bind`. An input and an output of one buffer type that refer to two objects are legal. Every reference of the object is compared when a `bind` is evaluated, so an input and an output of one action that two `bind` statements together make one object are reported with the second (tests/errors/flow-bind-input-output-joined). An equality constraint `i == o` between them is rejected the same way (see the entry on `==` between two flow object references).

> [!WARNING]
> **`==` between two flow object references, `constraint h.i == g.i;`, `constraint i1 == i2;`, `with { i1 == i2; }`**: 🟡 partial
> - LRM: 8.5.3, 13.4.3, 14.1, 13.1.11 h), 9.3.1.1
> - Message: `[PSS 3.1 Section 8.5.3] '...' and '...' are compared but are references to unrelated types '...' and '...': '...'`; `[PSS 3.1 Section 9.3.1.1] a buffer object shall be the output of exactly one action: the equality makes '...' and '...' one object: '...'`; `[PSS 3.1 Section 9.3.1.1] an action may not have the same buffer object as both an input and an output: the equality makes '...' and '...' of '...' one object: '...'`; `[PSS 3.1 Section 13.1.11] the default constraints of '...' and '...' contradict on '...', so they cannot refer to the same object: '...'`; `[UNSUPPORTED] flow object reference comparison (PSS 3.1 Section 8.5.3) is not yet supported: '...'`; `[UNSUPPORTED] flow object reference used as a value (PSS 3.1 Section 8.5.3) is not yet supported: '...'`; `[UNSUPPORTED] equality constraint that moves '...', a reference of an action already solved, to another flow object (PSS 3.1 Section 8.5.3) is not yet supported: '...'`; `[UNSUPPORTED] a solve of a flow object under the constraints of every action that inputs it (PSS 3.1 Section 13.4.3) is not yet supported: after the solve of '...' the flow object of '...' has values on which this constraint of '...' is false: '...'`, or `... has values on which this constraint of '...' cannot be evaluated (...): '...'`
> - Test: tests/samples/14_1_Implicit_binding_and_action_inferences/test_equality_one_object, test_equality_compound_with, test_equality_own_reuse, test_equality_own_with, test_equality_inferred_action, test_equality_own_retry, test_equality_two_consumers_inferred, test_equality_bound_output, test_equality_candidate_defaults, test_equality_candidate_constraints, test_equality_this, test_equality_handle_traversals, test_equality_untraversed_output, test_equality_untaken_branch; tests/errors/flow-equality-unrelated-types, flow-equality-two-producers, flow-equality-after-solve-two-producers, flow-equality-after-solve, flow-equality-input-output, flow-default-equality-contradiction, flow-default-equality-own-contradiction, flow-equality-not-equal, flow-equality-negated, flow-equality-nested, flow-equality-in-expression, flow-equality-own-and-sub, flow-ref-compared-with-value, flow-ref-used-as-value, flow-equality-example191, flow-equality-with-this, flow-consumer-constraint-equality
> - Notes: Two references are equal when they refer to the same object (8.5.3), so an equality constraint between two flow object references states that they refer to one object (14.1, Example 191; 13.4.3). PSSGen applies it as a `bind` of the two references, except for which output is the producer of the object (below), and does not give it to the solver (see the entry on `bind` of buffer objects). It is recognized at the top level of a member constraint or a `with` block, with each operand a path without index, in two forms. In a member constraint a path may start with `this`, the action that holds the constraint (`this.i1 == i2`, test_equality_this); in a `with` block `this` is the action that traverses (13.1.4), and a path that starts with it is not recognized: the comparison is reported as unsupported, as below (tests/errors/flow-equality-with-this). In the first, both are references of the action that holds the constraint, `i1 == i2`; it holds for each traversal of the action, applied when the traversal is recorded or the action inferred (test_equality_inferred_action), and the object it makes is that of the traversal: another traversal of the same handle refers to it only when a `bind`, or the second form, names the handle (test_equality_own_with). In the second, both are references of sub-action handles of a compound action, `h.i == g.i` (Example 191's c2), in a member constraint of the compound or the `with` block of its traversal (test_equality_compound_with), applied when the activity of the compound is evaluated, to every traversal of each handle, as a `bind` that names them, so all traversals of both handles refer to one object (test_equality_handle_traversals). An output that only equality constraints put on the object is its producer only when its action takes part in the scenario (14.1 a), 9.3.1.1 d)): the output of a handle that no traversal statement reaches decides no input, and the inputs on the object get their producer as unbound inputs do (test_equality_untraversed_output); an object on which a `bind` names an output has that output as its producer, as described in the entry on `bind` of buffer objects. While the activity is evaluated, an action whose traversal statement is not reached yet takes no part, so a consumer traversed in front of the output that an equality constraint names waits for its producer until the activity is evaluated (see README, Known limitations). An input of such an action, as one in a `select` branch that is not taken, is no consumer of the object (test_equality_untaken_branch). The operands are references of one flow object type (8.5.3: of the same reference type, or of a type derived from the other's; PSSGen has no derived flow object type), else the first error under Message (tests/errors/flow-equality-unrelated-types). The rules of 9.3.1.1 d) and f), and the comparison of the defaults through the references (13.1.11 h)), are those of a `bind`, with `the equality` in the message (tests/errors/flow-equality-two-producers, flow-equality-input-output, flow-default-equality-contradiction, flow-default-equality-own-contradiction); each message starts with the file, line and column of the left operand. When the references are of actions that an activity statement that reads a value has solved, outputs of two actions on the object are the 9.3.1.1 d) error, as when none is solved (tests/errors/flow-equality-after-solve-two-producers), and the stop of a `bind` that would move a reference of a solved action onto another object applies to the equality, with the message `[UNSUPPORTED] equality constraint that moves '...', a reference of an action already solved, to another flow object (PSS 3.1 Section 8.5.3) is not yet supported: '...'`: as the object kept is one with an output, it is met where the first form made an object of each traversal of a handle with two outputs, `o == p`, and an equality of the second form that names the handle makes them one after a statement that reads a value has solved them (tests/errors/flow-equality-after-solve). The inputs that it makes refer to one object read an output, or get an inferred action, together (see the entries on an input that reads an available output and on the inferred producer action). Each of their actions solves the object again, as for a `bind`, with the constraints kept for the actions solved before it on the object, and a solve that finds no values under them stops the run with its failure, which names them (tests/errors/flow-consumer-constraint-equality); the constraints kept for the consumers whose solve is not the last one on the object are checked as there when the scenario is complete, and a constraint that is not kept need not hold on the values printed, although 13.4.3 and Annex E b) 2) ii require it (see the entry on `bind` of buffer objects for the constraints kept, the order of the solves and the check). Every other comparison of a flow object reference is reported as unsupported with the comparison, where it is evaluated: `!=` (Example 192's c4 asks for two objects, tests/errors/flow-equality-not-equal), an equality under `!` (tests/errors/flow-equality-negated), an equality under `if`, or inside another expression, as an operand of `&&` (tests/errors/flow-equality-nested, flow-equality-in-expression), one between a reference of the action and one of a sub-action handle (a hierarchical binding, 11.10, tests/errors/flow-equality-own-and-sub), and one between a reference and an operand that is not a reference (tests/errors/flow-ref-compared-with-value). A reference read as a value elsewhere, as in `k < i`, gets the second unsupported message, with the path (tests/errors/flow-ref-used-as-value). Each starts with the file, line and column of the comparison or the path. Example 191 as written stops at its constraint c1, `gd1.src_data.val == gd2.src_data.val`, with `[REF] 'pss_top.root_a.gd1.src_data' is not bound`, as it does with a `bind` in place of c2 (tests/errors/flow-equality-example191); test_equality_one_object leaves c1 out, and traverses in sequence what Example 191 traverses in `parallel`.

- **Array of flow object references `input T b[N];`**: 🔴 unsupported
  - LRM: 9.3.4
  - Message: `[UNSUPPORTED] flow object reference array (PSS 3.1 Section 9.3.4) is not yet supported: '...'`
  - Test: tests/errors/lrm31-flow-object-array, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Of one dimension or more. The message starts with the file, line and column of `input` or `output` and quotes the declaration.

- **`input` / `output` of a `stream` or `state` object**: 🔴 unsupported
  - LRM: 9.3.2, 9.3.3
  - Message: `[UNSUPPORTED] stream flow object reference (PSS 3.1 Section 9.3.2) is not yet supported: '...'`; `[UNSUPPORTED] state flow object reference (PSS 3.1 Section 9.3.3) is not yet supported: '...'`
  - Test: tests/errors/flow-stream-reference, tests/errors/flow-state-reference, tests/errors/flow-stream-reference-bind
  - Notes: Reported before the action that declares the reference is solved and before any action is inferred for it; the message starts with the file, line and column of the declaration and quotes it. A `stream` or `state` type declaration, and a reference of an action that is not traversed and that no `bind` names, are not reported; a `bind` that names one stops with the message at the declaration of the first such reference it lists (tests/errors/flow-stream-reference-bind).

- **Resource claim `lock T r;`, `share T r;`**: 🔴 unsupported
  - LRM: 9.4.2
  - Message: `[UNSUPPORTED] resource claim (PSS 3.1 Section 9.4.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-resource-claim, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Every claim, of one resource object or of an array of them. The message starts with the file, line and column of `lock` or `share` and quotes the declaration.

> [!WARNING]
> **Inferred producer action for an unbound input**: 🟡 partial
> - LRM: 14.1, 14.3, 13.4.3, Annex E
> - Message: `[PSS 3.1 Section 14.1] cannot infer an action for '...': no action type outputs '...': '...'`; `[INFER] cannot infer an action for '...': no action type in the scope of '...' outputs '...'; action types of other components are not inferred: '...'`; `[PSS 3.1 Section 14.3] cannot infer an action for '...' of type '...': every candidate is left out: '...' contradicts the constraints on the input, '...' contradicts on the default of '...', '...' cannot be compared on the default of '...', ...: '...'`; `[PSS 3.1 Section 14.1] inferencing limit exceeded: the chain of actions inferred for '...' reaches its limit of 32, and no action type outputs '...' without an input of its own: '...'`; `[PSS 3.1 Section 14.1] inferencing limit exceeded: the chain of actions inferred for '...' reaches its limit of 32, and every action type that outputs '...' without an input of its own is left out: '...' contradicts on the default of '...', ...: '...'`; `[PSS 3.1 Section 14.1] inferencing limit exceeded: the chain of actions inferred for '...' reaches its limit of 32, and the activity of '...' needs another action for '...': '...'`; `[PSS 3.1 Section 14.1] inferencing limit exceeded: more than 1024 actions inferred for '...': '...'`; `[UNSUPPORTED] a solve of a flow object under the constraints of every action that inputs it (PSS 3.1 Section 13.4.3) is not yet supported: after the solve of '...' the flow object of '...' has values on which this constraint of '...' is false: '...'`, or `... has values on which this constraint of '...' cannot be evaluated (...): '...'`
> - Test: tests/samples/test_action_inference, tests/samples/13_1_11_Default_value_constraints/test_example157, tests/samples/14_1_Implicit_binding_and_action_inferences/test_qualified_flow_type, test_unbound_output, test_infer_chain_place, test_infer_candidate_constraints, test_reuse_solve_infer, test_bind_inputs_inferred, test_equality_one_object, test_equality_inferred_action, test_equality_candidate_defaults, test_equality_candidate_constraints, test_equality_untraversed_output; tests/errors/flow-infer-no-producer, flow-bind-inputs-read-before-producer, flow-infer-other-component, flow-infer-every-candidate-left-out, flow-infer-depth-limit, flow-infer-depth-limit-left-out, flow-infer-depth-limit-activity, flow-infer-depth-limit-compound, flow-infer-depth-limit-mutual, flow-infer-tree-limit, flow-consumer-constraint-inferred
> - Notes: An input that no `bind` names gets an inferred action when it reads no output of an earlier action, also when the solve of its action finds no solution with any of the outputs it could read (see the entry on an input that reads an available output). Its inputs are decided when the activity that traverses its action is evaluated and the action is next to be traversed. The inferred action is scheduled before the consumer (14.1 b) 1)); PSSGen traverses it right in front of the consumer, and an action inferred for an input of the inferred action right in front of that one, so a chain is traversed producer first (test_infer_chain_place). A `select`, `if` or `match` branch, and the order of a `schedule` block, are chosen before the inputs of the actions in it are decided, and are not chosen again: a branch whose input has no candidate ends the run with the 14.3 or 13.1.11 error, although another branch would complete (Example 196). With `-info`, each inferred action is logged as `Infer action: <type>`. The type is drawn from the action types in the scope of the compound action whose activity traverses the consumer that output the type of the input. When an action type of another component outputs it, the error is the `[INFER]` one: PSSGen does not infer actions of other components (14.2). The type of an output is compared with that of the input as a declaration, not by name, so an input that names its type qualified (`pkg_c::data_b`) gets a producer of that type, and an output of another type of the same name is not a candidate. The action types whose default constraints through their reference contradict those through the input, or cannot be compared with them, are left out before the type is drawn (13.1.11 h), see the entry on default constraints on the attributes of a flow object). When the action of the input has constraints that read nothing but the input object, a type whose constraints on its output contradict them, with those of the object type, is left out too, logged with `-info` as `Infer action: '<type>' is left out for '<input>': its constraints on '<output>' and those on the input cannot hold together` (14.3, Annex E b) 2) iii 1 and v: a candidate has consistent data constraints, and an inferred one is an anonymous instance of an action type, test_infer_candidate_constraints). That check reads only what the propagation of the solver reads, e.g. `o.v < 10` against `i.v == 50`; a contradiction it cannot see, e.g. through `&`, leaves the type in. When the defaults leave out every type, the error is the 13.1.11 one; when the constraints leave out at least one, the 14.3 error names each type with its reason, as the candidate list is empty (Annex E b) 2) vi, tests/errors/flow-infer-every-candidate-left-out). The LRM leaves the inferencing limit to the tool and requires an error when it is exceeded (14.1, 5.3.2); PSSGen's limits are these. A chain holds at most 32 inferred actions for one input written in an activity: the 32nd is drawn only from the types without an input of their own, as a terminating action (Annex E c)), and when none is left the run stops with the limit error (tests/errors/flow-infer-depth-limit, flow-infer-depth-limit-left-out). The actions inferred for the inputs of the actions in the activity of an inferred action continue its chain, also through the activities of compound actions that it traverses and that are not inferred; a type without an input of its own whose activity needs another inferred action makes the chain longer than 32, and the run stops with the limit error that names the activity that holds the input (tests/errors/flow-infer-depth-limit-activity, flow-infer-depth-limit-compound, flow-infer-depth-limit-mutual). At most 1024 actions are inferred for one such input, its chain and the chains of the other inputs of the actions in it together (tests/errors/flow-infer-tree-limit). Each error starts with the file, line and column of the declaration of the input and quotes it. PSSGen deviates in the solve of the object: the consumer solves the object of its inferred action again, with its own constraints, the defaults of every reference and the regular constraints of the inferred action that are kept (as for a `bind`, see its entry): a `post_solve` of the inferred action reads the values of its own solve, a template that reads the object prints those of the consumer's solve, and a regular constraint of the inferred action that is not kept need not hold on them. Only an input gets an inferred action (14.1 a)): an output that no `bind` names gets an object of its own, and no consumer is inferred for it. An input that `bind` statements or equality constraints bind to other inputs only, or equality constraints only to outputs of actions that take no part in the scenario (test_equality_untraversed_output), is not bound to an output either (14.1 a)), and a buffer object is the output of exactly one action (9.3.1.1 d)): its object gets one producer, decided with the first of its consumers to be traversed: an output it reads when every reference to it is of one action (see the entry on an input that reads an available output), else an action inferred in front of that consumer, and the others read it (test_bind_inputs_inferred, test_equality_one_object, test_equality_inferred_action). The types are compared with the defaults through every reference to the object (13.1.11 h)) and with the constraints of each of its consumers that read nothing but the object (Annex E b) 2) ii: the constraints of every action connected to the object); with `-info` a type left out is logged with the input through which (test_equality_candidate_defaults, test_equality_candidate_constraints). That check only leaves types out; each consumer solves the object again, with the constraints kept for the actions solved before it. A consumer whose constraints contradict them stops the run with the failure of its solve, which names them (tests/errors/flow-consumer-constraint-inferred; see the entry on `bind` of buffer objects for the constraints kept, the order of the solves and the check when the scenario is complete). Such an input is not solved before the activity is evaluated, as an unbound one (see README, Known limitations; tests/errors/flow-bind-inputs-read-before-producer). 14.1 a) also names a stream output that is not bound to an input; a stream reference is not supported (see the entry on `input` / `output` of a `stream` or `state` object).

> [!WARNING]
> **An input that reads an available output, with no `bind`**: 🟡 partial
> - LRM: 14.1, 13.1.11, 13.4.3
> - Test: tests/samples/14_1_Implicit_binding_and_action_inferences/test_reuse_output, test_reuse_default_conflict, test_reuse_default_not_held, test_reuse_constraint_not_held, test_reuse_enclosing_values, test_reuse_consumer_default, test_reuse_solve_next_output, test_reuse_solve_infer, test_reuse_solve_foreach, test_reuse_solve_unique, test_reuse_solve_older_foreach, test_reuse_solve_error, test_reuse_eval_error, test_reuse_object_in_solve, test_reuse_no_value, test_reuse_retraversed_handle, test_reuse_retraversed_names, test_reuse_retraversed_compound_names, test_reuse_nested_object, test_reuse_before_retraversal, test_reuse_flush_before_bind, test_example157_sequential, test_infer_chain_place, test_infer_candidate_constraints, test_equality_own_reuse, test_equality_own_retry, test_equality_two_consumers_inferred, test_equality_bound_output; tests/samples/13_1_11_Default_value_constraints/test_flow_object_default_inferred, test_flow_object_default_infer_undecided; tests/errors/flow-reuse-no-completion, flow-reuse-no-completion-propagate, flow-reuse-default-not-constant
> - Notes: Each input of an action that no `bind` names, in the order of declaration, reads the output of an action traversed or inferred before it when one is available, and gets an inferred action only when none is (see the entry on the inferred producer action). The outputs of the type of the input that the actions of the run completed are tried most recent first, in any activity. An output is available when the activity that traverses its action is evaluated, so that no later `bind` can name it (test_reuse_flush_before_bind); when every traversal of the handle of its action is solved, as a later one solves the object again (test_reuse_before_retraversal); and when every action of the scenario that refers to its object is solved or reads it unchanged, as an action whose solve is still in progress, such as the consumer of an inferred action that is traversed when that solve finds no solution, draws it again (test_reuse_object_in_solve). Several inputs can read one output (test_reuse_output). Inputs of one action that an equality constraint or a `bind` makes refer to one object read one output together, each checked as below, and are decided again together (test_equality_own_reuse, test_equality_own_retry, tests/samples/11_9_Explicitly_binding_flow_objects/test_bind_inputs_retry). PSSGen deviates for an object that inputs of two or more actions refer to and no output does, as a `bind` of inputs only or an equality constraint between inputs of two actions makes: it reads no output, and an action is inferred for it, although one is available (14.1 b) 1)), logged with `-info` as `Reuse: no output is tried for '<input>': its flow object is also the input of '<input>'`, or, when that input is of another traversal of the same action handle, `... is also the input '<name>' of another traversal of '<handle>'` (test_equality_handle_traversals); an input of an action that takes no part in the scenario, as one in a `select` branch that is not taken, is not counted (test_equality_untaken_branch); the first consumer would be solved on the values of the output before the solve of the next one, which, when it finds no solution with them, could not take the output back (test_equality_two_consumers_inferred). An output that a `bind` or an equality constraint binds to an input of an action not yet solved is not available (test_equality_bound_output). The input reads the values unchanged: the solve of its action gives the object no new values, and its constraints that also read its own fields are solved with those values (test_reuse_consumer_default). An output is passed over, and the next one tried, when the defaults in effect through its references and through the input contradict (13.1.11 h), test_reuse_default_conflict), also through a reference whose action is not traversed, as for a `bind`; when a default in effect through the input does not hold on its values as an equality (test_reuse_default_not_held), or cannot be evaluated on them, which only a default whose value is not a constant expression gives (13.1.11 allows only a constant expression; the solve of the action inferred instead then stops where it reads the value, tests/errors/flow-reuse-default-not-constant); or when a constraint of the action of the input that is an expression, reads the object and otherwise reads only decided values does not hold on them (test_reuse_constraint_not_held, test_reuse_enclosing_values). Once the action of the input is traversed, as when the input is decided again after its solve (see below), an output is also passed over when the constraints of that action that are expressions and read its `int`, `bit` or `bool` rand fields and otherwise only the object and decided values, at least one of them the object, leave one of those fields no value in the propagation of the solver, from the domains of their declarations (test_reuse_no_value); before the traversal those fields do not exist, and the solve judges such constraints. A value is decided when it is a constant, a field of an action whose solve and `post_solve` are complete, such as `this.f` in the `with` block of the traversal (13.1.4), or an attribute of a buffer object that a reference of such an action refers to and that no reference of the action of the input refers to, other than one that reads it unchanged (test_reuse_retraversed_handle: the solves of later traversals of a handle come after that of the action); a field of a buffer type declared in a buffer type (9.3.1.1 c)) counts as an attribute of the object it is in (test_reuse_nested_object); a field of the action of the input, of a component, or of an action not solved yet is not. An output is also passed over when such a constraint, or a default as above, cannot be evaluated on its values, as for a division by zero (8.5.1, test_reuse_eval_error). The other constraints, those that read an undecided value and those that are not an expression (`if`, `foreach`, `unique`, ...), hold or fail in the solve of the action. When that solve finds no solution, or stops with an error while an input reads an output, such as a division by zero (test_reuse_solve_error), whether or not the values of the output give that error, the last input of the action, in the order of declaration, that reads an output is decided again: the outputs not yet tried for it are tried as above, and when none is left an action is inferred for it, as when no output is available, and traversed right in front of the action, its own inputs decided first; then the solve starts again (14.1: the tool executes a valid completion of the model; test_reuse_solve_next_output, test_reuse_solve_infer, test_reuse_solve_foreach, test_reuse_solve_unique, test_reuse_solve_older_foreach). The draws of the solve that is taken back are undone, so the random values that follow are those of a run that does not try that output, apart from the place of the inferred action (test_reuse_solve_foreach). An error of a solve in which no input reads an output ends the run, as without an output to read: a division by zero in a draw ends the run, also when other values would avoid it. So an error that the values of the output do not give, as `10 / z` with `z == 0` in the action itself, ends the run in the solve that follows the inference, so an action is inferred for the input before that error is reported. Only when no input of the action reads an output does the solve go on to the next component context, and when none is left the run ends with the failure of the last solve (tests/errors/flow-reuse-no-completion, flow-reuse-no-completion-propagate). The search is not exhaustive: each output is tried once for an input, an input that gets an inferred action is not decided again, and an input decided again does not make the inputs declared before it be decided again. With `-info`, `Reuse output: <type>.<output> for <type>.<input>` is logged for each input that reads an output, and `Reuse: output '<output>' not reused for '<input>': ` and the reason for an output passed over, once for each output and each input declaration, per `with` block of the traversal of its action (traversals without one count as one); an output of an inferred action is named `'<type>.<output>' of the action inferred for '<input>'`, and an output of a handle that is traversed more than once, whose traversals have one path, `'<output>' (traversal <i> of <n>)` (test_reuse_retraversed_names), or, when the handle of an action above it is, `'<output>' (traversal <i> of <n> of '<handle>')` (test_reuse_retraversed_compound_names); the reason quotes a regular constraint as its expression without the spaces and without a location, for a constraint that cannot be evaluated is `'<constraint>' cannot be evaluated on its values (<error>)`, for a failed solve is `the solve of '<action>' finds no solution with its values (<failure>)`, for a solve stopped by an error is `the solve of '<action>' stops with an error while it reads this output (<error>)`, and for a field left no value is `the constraints of '<action>' leave no value of '<field>' with its values`. PSSGen deviates where the LRM looks ahead: an action traversed in front of the consumer is solved before the consumer is reached, so without the defaults through the consumer's input, and when those do not hold on its values, the consumer gets an inferred action where the LRM binds it to the traversed one (Example 157 written in sequence, test_example157_sequential). A `post_solve` of an action that assigns an attribute of its input changes the object for every action that refers to it: templates print the assigned value, also that of the producer, and a later input reads it, the constraints of the producer not checked again.

- **`pool` declaration**: 🔴 unsupported
  - LRM: 12
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitComponent_pool_declaration(): Syntax is not yet supported: '...'`

- **Range or several indexes in a pool binding path, `bind p mem[0..2].*;`, `bind p mem[0][1].*;`**: 🔴 unsupported
  - LRM: 12.3.1
  - Message: `[UNSUPPORTED] range in a bind path (PSS 3.1 Section 12.3.1) is not yet supported: '...'`, `[UNSUPPORTED] more than one index on a bind path element (PSS 3.1 Section 12.3.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-bind-range
  - Notes: The message starts with the file, line and column of the bind path. A list of values `[1, 2]` counts as a range. Pools are unsupported, so the `pool` declaration is reported with it.

## Randomization And Constraints

- **Member constraints, named and unnamed, with `==`, relational, `&&`, `||` and `in` expressions**: 🟢 supported
  - LRM: 13.1.1, 13.1.5
  - Test: tests/samples/test_with_constraint_ops, tests/issues/43, tests/issues/43_product, tests/issues/65, tests/issues/65_propagate
  - Notes: Comparisons that share a random field, e.g. `a < b; b < c;`, are solved together: a draw of one field that leaves another no value is drawn again and is not reported as `[OVERCONSTRAINT]` (see README, Constraint solvers). A `||` of comparisons is solved on a field of any width: `v in [1..3] || v in [7]` on a `rand int v`, `w < 3 || w > 0xFFFFFFF0` on a `rand bit[32] w`, and `a == 1 || b == 2` on two `rand int` fields (tests/issues/65). The first attempt of the default solver narrows no field by a `||` and only checks its draws, so on a wide field it uses up its draws, and the second attempt, `-solver propagate`, which narrows the fields, finds the values.
  - Limitations: a product of fields under `-solver propagate`, and wide fields in a chain inside `if` or `foreach`, can use up `-set_random_limit` (see README, Known limitations).

- **Constraints that the draws of a solve do not satisfy**: 🟢 supported
  - LRM: 13.1.1, 13.4.5
  - Message: `[RANDOMIZE] randomize fail in the solve of '...': the values of the last draw do not satisfy '...'`
  - Test: tests/errors/randomize-fail-unique, randomize-fail-unique-propagate, randomize-fail-comp-constraint, randomize-fail-domain-not-rand, randomize-fail-if-body, randomize-fail-foreach-body
  - Notes: A solve that uses up `-set_random_limit` draws ends the run with the message, which the entries of this document call `randomize fail`. It names the action solved and the first constraint that the check of the last draw found not to hold, and starts with the file, line and column of that constraint: of the constraint in the body for an `if` or `foreach` constraint, of the field for the domain of its type. With the default solver the draw is the last one of the first attempt (see README, Constraint solvers). The constraint is where to look first, not a proof: another constraint may be the one that cannot hold, and a model that has a solution can use up its draws too. A constraint whose operands are all non-random cannot be met by drawing again, so PSSGen warns `PSS-WARNING: ...: Use '...' expression without random variable in constraint block is meaningless: ...` (`Use 'in' expression to non-random variable ...` for `in`), with the location of the constraint, once per run for each constraint.

- **`dynamic constraint`**: 🔴 unsupported
  - LRM: 13.1.1
  - Message: `[UNSUPPORTED] dynamic constraint (PSS 3.1 Section 13.1.1) is not yet supported: '...'`
  - Test: tests/errors/lrm31-dynamic-constraint, tests/errors/default-dynamic
  - Notes: The message starts with the file, line and column of `dynamic`. PSS 3.1 deprecates dynamic constraints; the replacement is a generic constraint with no parameters, `constraint N() { ... }` (13.1.1 NOTE), which is unsupported too (see the next entry). A `default` or `default disable` constraint in it, which rule g) of 13.1.11 forbids under generic constraints, gets the same message.

- **Generic constraint `constraint N(...) { ... }`, also `static` and of the value form `constraint numeric N(...) e;`, in a package, component, struct, action, or flow or resource object**: 🔴 unsupported
  - LRM: 13.1.2
  - Message: `[UNSUPPORTED] generic constraint (PSS 3.1 Section 13.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-generic-constraint, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of `constraint`, or of `static`. A `(` right after the name makes a declaration generic (13.1.2), so `constraint c();` and `constraint c() -x > 0;` are generic constraints, not fixed constraints that call `c`. A constraint with a name and no parameter list is a fixed constraint and always holds. The value form ends in one `;`, as in Example 139 (Syntax 58 prints two).

- **Constraint whose expression, or an operand of its `&&` / `||`, is a reference of type bool or a negation, e.g. `b;`, `!b;`, `!(x == 1);`, `is_small(x);`**: 🟢 supported
  - LRM: 13.1.5
  - Test: tests/issues/114, tests/issues/114_propagate, tests/errors/constraint-bool-path-false, tests/errors/constraint-not-int, tests/errors/flow-equality-negated
  - Notes: The constraint holds when the expression is true. A reference to a field of type bool is solved as `<field> == true`, its negation as `<field> == false`, and the negation of a comparison as the comparison with the opposite operator, `!(x < 4)` as `x >= 4`, with both solvers. A call of a function that returns bool narrows no field, and neither does the negation of a call, of `in`, of `&&` or `||`, or of another negation, nor a `||` that has a reference of type bool or a negation as an operand: the check of each draw evaluates them, so one that few values of a field satisfy can end in randomize fail (see the entry on constraints that the draws of a solve do not satisfy). The operand of `!` is of type bool; an integer operand, `!k`, stops with `PSSIntVal::LogicalNot is not implemented`. A negation whose operand compares two flow object references, `!(i1 == i2)`, gets the unsupported message of that comparison, which starts with its file, line and column (see the entry on `==` between two flow object references).

- **Constraint whose expression, or an operand of its `&&` / `||`, is none of a comparison, `in`, a reference of type bool or a negation, e.g. `x + 1;`, or `k;` with an integer field `k`**: 🔴 unsupported
  - LRM: 13.1.5
  - Message: `PSSExpression.deduceDomain()`: `PSSAddExpression.deduceDomain() is not implemented`
  - Test: tests/errors/constraint-int-path, tests/errors/constraint-int-call
  - Notes: The class names the kind of expression; a reference, and a call of a function that returns no bool, is `PSSRefPathExpression`.

- **In-line `with` constraints, including names of the containing action and `comp`**: 🟢 supported
  - LRM: 13.1.4
  - Test: tests/samples/test_pss3.1_example143_name_resolution_inside_with_constraint_block

- **A name in an action that is a field of an action traversing it**: 🟢 supported
  - LRM: 18.3, 13.1.4
  - Message: `[PSS 3.1 Section 18.3] '...' is a field of the traversing action '...' and is not visible in '...'; pass the value to '...' with an in-line constraint on its traversal (PSS 3.1 Section 13.1.4)`
  - Test: tests/issues/49, tests/issues/27, src/test/java/pssgen/inst/NameResolutionTest.java
  - Notes: Rejected, as the LRM requires, in member constraints, activities, exec blocks (read or assigned), templates, field initializers and array sizes, and in the constraints of a struct field of the action, however many traversals up the field is. For an index or iterator of the traversing action's activity the message says `is a repeat index in the activity of` or `is a foreach iterator or index in the activity of`; for a handle traversed in another action's activity it says `is an action handle of the traversing action '...' and is not visible in '...'; traverse it in the activity of '...'`. An in-line `with` constraint sees the fields, handles and activity variables of the containing action, one action up and no further; a name two or more traversals up is reported as `... is not visible in an in-line constraint in '...', which sees the fields of '...' and of the traversed action; ...`. A static const or enum item of the component is found although a traversing action has a field of the same name. A field of the root action or of a component is still reached by its absolute path, `pss_top.root_a.<field>` or `pss_top.<field>` (see the entries in Components And Actions).

- **Unqualified enum item where an enum is expected, while a field or local has the same name**: 🟢 supported
  - LRM: 18.3
  - Test: tests/samples/test_enum_expected_type, test_enum_expected_in_match_args, test_enum_expected_return
  - Notes: The item wins, as 18.3 a) requires, on the right of `=` to an enum field, in an enum field's initializer, opposite an enum field in `==` and `!=`, in the `[...]` of `in` and of a `match` choice on an enum field, in a function argument for an enum parameter, and in the `return` statement of a function returning an enum (8.4.3). A cast to an enum type is unsupported (see the 7.12 entries).

- **Implication `a -> b`**: 🔴 unsupported
  - LRM: 13.1.6
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitImplication_constraint_item(): Syntax is not yet supported: '...'`

- **`if` / `else if` / `else` constraints**: 🟢 supported
  - LRM: 13.1.7
  - Test: tests/samples/test_if_constraint_item, tests/issues/43_if, tests/issues/43_unsat

- **`foreach` constraints**: 🟢 supported
  - LRM: 13.1.8
  - Test: tests/issues/42, tests/issues/43_foreach, tests/samples/7_9_Collections/arrays/test_array_constraint_foreach_iterator, test_array_constraint_foreach_nested, tests/samples/7_9_Collections/lists/test_list_rand_elements
  - Notes: Over a `rand` array or list named by a path without a call, the iterator is an alias of the element (13.1.8 c)): a constraint on the iterator constrains the element. The path may have indexes, `foreach (e : ps[1].sl)`; an index is read with its current value, as in any other path of the constraint, also when it is random (tests/samples/7_9_Collections/lists/test_list_rand_foreach_indexed). With a random index, the domains that a rejected draw narrowed for the elements it selected stay narrowed in the later draws, so those elements tend to take the constrained values although the final index selects other elements, and an index that no constraint bounds may favor some of the elements in range: the solution is biased, and the constraints hold. Over a `rand` array or list of arrays or lists the iterator is an alias of the inner collection, so a `foreach` constraint on the iterator constrains the inner elements. Over a collection without `rand`, the value of a path with a call, e.g. `foreach (e : s.to_list())`, and a value list literal, the iterator holds a copy of the value.

- **`forall`**: 🔴 unsupported
  - LRM: 13.1.9
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitForall_constraint_item(): Syntax is not yet supported: '...'`

- **`unique`**: 🟢 supported
  - LRM: 13.1.10
  - Message: `[PSS 3.1 Section 13.1.10] the operand of unique without braces shall be an array or a list: '...'`; `[PSS 3.1 Section 8.5.9] an index of an array slice shall be an integer expression: '...'`
  - Test: tests/samples/test_unique, tests/samples/13_1_10_Unique_constraints/test_unique_array, test_unique_slice, test_unique_slice_propagate, test_unique_empty_slice, test_unique_list, test_unique_elements, test_unique_scopes; tests/issues/122, 122_propagate, 122_sets; tests/errors/unique-operand-set, unique-operand-map, unique-operand-scalar, unique-operand-struct, unique-slice-index-type, unique-nonrand-duplicate, unique-undeclared-function, unique-undeclared-field
  - Notes: Both forms of Syntax 64, each with one `;`: `unique {a, b, c};` and `unique arr;` (Examples 151 and 152). Without braces the operand is one array or list, `rand` or not, named by a path that may have indexes, also through the iterator of a `foreach` constraint (`foreach (r : rows) unique r.v;`, test_unique_scopes); the values of its elements are pairwise different, compared as `==` compares them (8.5.3), so the elements may be enums, bools, strings, structs, or arrays and lists, which are compared element by element (test_unique_elements). For a `rand` list the elements are those it has when it is randomized, after `pre_solve` (test_unique_list). A slice `unique arr[a..b];`, `arr[a..]` or `arr[..b]` takes the elements from index a, when a is not negative, to index b, when b is below the size; a slice with a greater than b, a not below the size or b negative is empty and the constraint holds (test_unique_empty_slice). The indexes are evaluated with the values of each draw and may be random, as in Example 153 (test_unique_slice). The kind of the operand and the type of the indexes are checked when the constraint is evaluated, with the file, line and column of the operand; a constraint that is never evaluated, such as one in an `if` branch that never holds, is not reported. An index of an enum type is not reported either: it is read as its numeric value, as the index of `arr[e]` is. A slice in the braces, `unique {arr[0..1]}`, is the error of the sub-string entry. In the brace form every operand is resolved each time the constraint is evaluated, also the only operand of `unique {x}`, so a field or a function that is not declared is reported (`... is not defined.`; tests/errors/unique-undeclared-field, unique-undeclared-function); an operand may call a declared function, whose result is then one of the values. In the brace form a collection named alone, `unique {l}`, is unique by itself and does not constrain its elements, and `unique {l, m}` makes two lists differ (tests/samples/7_9_Collections/lists/test_list_rand_unique_brace). The first attempt of the default solver narrows no domain by `unique`: it draws all fields again until the values are unique, which fails when the number of elements is close to the number of values they can take. The propagating solver, which the default solver then runs (README.md, Constraint solvers), takes each value that an operand has from the domains of the other operands, so `unique` on 16 elements of `bit[4]` gives each of the 16 values once (tests/issues/122, 122_propagate, 122_sets). It does so for a `unique` that is a constraint of its own or in a constraint block, not in an `if` or `foreach` constraint, whose operands are int or bit fields named without a call and without an index or a slice index that reads a random field; a `unique` on enums, bools, strings or aggregates, and one of the other forms, is only checked, so there the number of elements must stay well below the number of values, or the solve ends in `randomize fail`. Operands with different domains can still end so: the fields are drawn in the order of the constraints, and a value drawn for one field may be the last value of another. An operand without `rand` is checked, not drawn: values that are not unique end in `randomize fail`, as in the brace form (tests/errors/unique-nonrand-duplicate).

- **`default x == c;` that no other constraint contradicts**: 🟢 supported
  - LRM: 13.1.11
  - Test: tests/samples/13_1_11_Default_value_constraints/test_default_basic

- **`default x == c;` that another constraint contradicts**: 🟢 supported
  - LRM: 13.1.11
  - Message: `[OVERCONSTRAINT] '...' is over-constrained`
  - Test: tests/issues/15
  - Notes: Reported as a contradiction, as the LRM requires; also tests/samples/13_1_11_Default_value_constraints/test_override.

- **Several default constraints on one field**: 🟢 supported
  - LRM: 13.1.11
  - Test: tests/samples/13_1_11_Default_value_constraints/test_precedence_context, test_precedence_order; tests/issues/50
  - Notes: Rule d): a default from a higher-level containing context overrides one from a lower-level context (the `with` block of a traversal over the action type, the action over the struct type of a field, a struct over the struct type of its field), and in one context the later one overrides the earlier one. Only the overriding default is in effect; a constraint that contradicts it is reported (tests/samples/13_1_11_Default_value_constraints/test_override_contradiction). Precedence of a derived type over its base type does not arise, because type inheritance is unsupported.

- **`default x == c;` in a struct type**: 🟢 supported
  - LRM: 13.1.11
  - Message: `[OVERCONSTRAINT] '...' is over-constrained`
  - Test: tests/samples/13_1_11_Default_value_constraints/test_struct_default, test_example154
  - Notes: Holds for every `rand` instance of the struct, the elements of a `rand` array of the struct included; a constraint of a containing context that contradicts it is reported with the message (test_struct_default_contradiction). A struct instance that is not `rand` is not randomized, and the defaults of its type do not apply to it.

> [!WARNING]
> **Default constraints on the attributes of a flow object, `default x == c;` in a flow object type or `default o.x == c;` in an action**: 🟡 partial
> - LRM: 13.1.11 h)
> - Message: `[PSS 3.1 Section 13.1.11] the default constraints of '...' and '...' contradict on '...', so they cannot refer to the same object: '...'`; `[PSS 3.1 Section 13.1.11] the default constraints of '...' and '...' cannot be compared on '...': '...' (...) of '...' gives no value to compare (...): '...'`; `[PSS 3.1 Section 13.1.11] cannot infer an action for '...' of type '...': the default constraints of every candidate contradict those of the reference: '...' on '...', ...: '...'`; `[PSS 3.1 Section 13.1.11] cannot infer an action for '...' of type '...': the default constraints of every candidate contradict those of the reference or cannot be compared with them: '...' contradicts on '...', '...' cannot be compared on '...', ...: '...'`; `[OVERCONSTRAINT] '...' is over-constrained; the default constraints on it: '...' (...) through '...'`; `[OVERCONSTRAINT] '...' is over-constrained; the default constraints on flow object attributes in this solve: '...' (...) through '...'`; `randomize fail; the default constraints on flow object attributes in this solve: '...' (...) through '...'`
> - Test: tests/samples/13_1_11_Default_value_constraints/test_flow_object_default, test_flow_object_default_inferred, test_flow_object_default_with, test_flow_object_default_branch, test_flow_object_default_infer_undecided, test_flow_object_default_comp_restart, test_flow_object_default_disable_behind_bind, test_flow_object_default_override_behind_bind, test_flow_object_default_propagate, test_flow_object_default_comp_restart_propagate, test_flow_object_default_bind_in_repeat, test_flow_object_default_constant_values, test_example157; tests/samples/14_1_Implicit_binding_and_action_inferences/test_reuse_default_conflict, test_reuse_default_not_held, test_reuse_consumer_default, test_example157_sequential; tests/errors/flow-default-override-bind, flow-default-bind-contradiction, flow-default-with-at-bind, flow-default-with-after-bind, flow-default-with-retraversal, flow-default-retraversal-label, flow-default-disable-bind, flow-default-consumer-contradiction, flow-default-overconstraint-other-object, flow-default-retry-limit, flow-default-no-candidate-type, flow-default-infer-mixed, flow-default-hierarchical-bind, flow-default-not-constant-value, flow-default-not-constant-condition, flow-default-not-constant-retraversal, flow-default-bind-in-repeat, flow-default-producer-constraint, flow-default-second-bind, flow-default-join-overconstraint; src/test/java/pssgen/solver/FlowDefaultsCompareTest.java
> - Notes: Rules d) and e) select the defaults for each input and output reference separately: those of the object type and of the struct types in it, and those of the action of the reference, its type and the `with` block of its traversal, that name an attribute through the reference. A default or default disable constraint through one reference does not override or remove one through another. Every solve that randomizes the object applies the defaults in effect through each of its references, each as an equality, so a producer is solved with the defaults of its consumers, and its `post_solve` reads the values they give (Example 157). An input that no `bind` names and that reads the output of an earlier action does not randomize the object: the output is read only when the defaults through the input do not contradict those through its other references and hold on its values (see the entry on an input that reads an available output). A reference counts only when its action is recorded for traversal, or traversed, when the solve starts; the consumer in an `if` branch that is not taken does not count. PSSGen deviates where an activity statement reads a value (`if (n > 0)`, `repeat (h.n)`, ...): the statement solves the sub-actions recorded in front of it, so a producer in front of it is solved without the defaults of a consumer traversed behind it, and the consumer's own solve then gives the object those defaults. A contradiction between the defaults of the two references is still reported in that order; a regular constraint of the producer that contradicts a default of the consumer is not, and the consumer's value replaces the producer's. Each traversal of one action handle has references of its own, so the traversals of one handle make more than two references to one object. Two references whose defaults give one attribute different values cannot refer to one object: a `bind` of them is an error, whether or not the handles are traversed, with the `bind` in front of the traversals or behind them (the rule of Example 158; the `bind` is written in the activity, as a `bind` in the action body is a syntax error). The message starts with the file, line and column of `bind`; when the two are traversals of one handle, the second is named `'c.i' of another traversal of 'c'`. The references are compared when the evaluation of the activity that holds the `bind` is complete, with the `with` blocks and the traversals of bound handles written in front of the `bind` or behind it, and before the sub-actions recorded by that activity are solved. Where an activity statement solves sub-actions before then, the references recorded for traversal are compared before that solve, and a contradiction found then is reported with the same message. Two `bind` statements that name one reference make one object (see the `bind` entry), and the references of both are compared: a contradiction is reported with the `bind` that bound the later of the two references (tests/errors/flow-default-second-bind). An inferred action is drawn only from the action types whose defaults through their reference can be compared with those of the input it completes and do not contradict them; an input with no default in effect draws as before. With `-info`, each type left out is logged as `Infer action: '<type>' is left out for '<reference>': ` and the reason. When every type is left out, the error names each one with the attribute and whether it contradicts or cannot be compared; it starts with the file, line and column of the declaration of that input and quotes it. When the defaults of two references to one object cannot be compared, because one is on an array as a whole (see the entry on it), its value or condition cannot be evaluated as a constant expression, or it gives a string attribute a value that is not a string or another attribute a string (8.5.3; tests/errors/flow-infer-default-number-on-string, flow-infer-default-number-on-string-candidate, flow-infer-default-string-on-number, flow-default-string-on-number-bind), the `bind` stops with a message that names that default, a string literal with its quotes. Such a default is compared only on its own attribute: it does not stop a `bind` with a reference whose defaults are on other attributes, and it does not leave out an inferred action type whose defaults are on other attributes. When the solve leaves an attribute of a flow object no value and defaults apply to that attribute, the over-constrained message names those defaults, each with its file, line and column and the references it applies through. When the failure is about another field, about an attribute of another object, or about the retry limit, the message lists the defaults on flow object attributes in that solve instead. An attribute of a flow object is named through the output reference of the object, or through the first reference bound to it when it has no output (`'pss_top.root_a.send.msg.v'`). The defaults hold in every solve; a regular constraint of one action on the object holds in the solves of the actions solved after it when it is kept (see the entry on `bind` of buffer objects) and in no solve before it, so the producer's solve does not meet the regular constraints of a consumer, and a consumer whose constraint contradicts a default stops with the over-constrained message in its own solve (13.4.3; tests/errors/flow-default-consumer-contradiction).

> [!WARNING]
> **Default constraint under `if` / `else` with a constant condition**: 🟡 partial
> - LRM: 13.1.11
> - Test: tests/issues/31
> - Notes: Only the defaults of the branch the condition selects apply. A condition on a random field, which the LRM forbids, is not reported; it is evaluated against the field's value before and after the draw.

- **`default disable x;`**: 🟢 supported
  - LRM: 13.1.11
  - Test: tests/samples/13_1_11_Default_value_constraints/test_default_disable, test_disable_aggregate, test_example155; tests/issues/50
  - Notes: Removes the defaults on `x` that it overrides by rule d); a default of a higher-level context, or a later one in the same context, applies again. On a struct, an array or an array element it removes the defaults on every attribute under it (rule e). Under a constant `if` it takes part only in the selected branch (test_precedence_order).

- **`default` or `default disable` on an attribute that is not `rand`**: 🟢 supported
  - LRM: 13.1.11
  - Message: `[PSS 3.1 Section 13.1.11] default constraint on a non-rand attribute: '...'`, `[PSS 3.1 Section 13.1.11] default disable constraint on a non-rand attribute: '...'`
  - Test: tests/errors/default-non-rand, default-disable-non-rand
  - Notes: The error rule c) requires, reported when the action that holds the constraint is solved. A `rand` field of a struct instance that is not `rand` is accepted.

- **`default x == {...};` on an array, a list or a struct as a whole**: 🟢 supported
  - LRM: 13.1.11
  - Test: tests/issues/74, tests/issues/74_propagate
  - Notes: Rule e): the default is one on each rand scalar attribute that the aggregate comprises; a field that is not rand keeps its value, and an aggregate with no rand scalar attribute takes no default. A default on one element (`default a[1] == 9;`) overrides it for that element, and `default disable a[2];` removes it there, while the other elements keep the values of the whole default; a default on the whole aggregate that is later in the same context, or in a higher-level one, overrides those on its elements. The right side is an aggregate literal or another aggregate of the same type. The same holds for a default in a struct or flow object type, and with both solvers. A default that gives a list a value of another size than the list has is met by no draw and ends in `randomize fail`.

- **`default` or `default disable` in the body of a `foreach` constraint**: 🔴 unsupported
  - LRM: 13.1.11
  - Message: `[PSSMemberPathElemExpression] ... is not defined.`
  - Test: tests/errors/default-under-foreach
  - Notes: The message names the iterator of the `foreach`. This includes a default in a struct or flow object type, which was ignored before and now ends in this error.

> [!WARNING]
> **Large arrays of structs with struct-type defaults**: 🟡 partial
> - LRM: 13.1.11
> - Notes: A default in the struct type adds one default per element and attribute, and the solver joins them one by one in every retry. A `rand array<struct,2000>` with two such defaults did not finish in 300 s with `-solver retry` (8 s with `-solver propagate`); 400 elements take about 4 s.

- **Soft constraint `soft x > 10;`**: 🔴 unsupported
  - LRM: 13.1.12
  - Message: `[UNSUPPORTED] soft constraint (PSS 3.1 Section 13.1.12) is not yet supported: '...'`
  - Test: tests/errors/lrm31-soft
  - Notes: The message starts with the file, line and column of `soft`; it quotes the soft constraint item, without the `constraint` before it. It is reported in a member constraint, an in-line `with` constraint and the bodies of `if` and `foreach` in them; under an implication or `forall` the message of that construct comes first.

- **`dist` directive, `dist x in [0..3 := 1, 4 :/ 2];`**: 🔴 unsupported
  - LRM: 13.1.13
  - Message: `[UNSUPPORTED] dist directive (PSS 3.1 Section 13.1.13) is not yet supported: '...'`
  - Test: tests/errors/lrm30-dist
  - Notes: The message starts with the file, line and column of `dist`.

- **Constraint on an element of a `rand` list that does not exist when the list is randomized**: 🟢 supported
  - LRM: 13.4.2
  - Message: `[PSS 3.1 Section 13.4.2] Rand list '...' has N elements when it is randomized, so the constrained element does not exist: '...'`
  - Test: tests/errors/rand-list-element-missing, rand-list-element-missing-after-if, rand-list-element-missing-before-if, rand-list-element-missing-after-foreach, tests/errors/rand-list-index-never-in-range, tests/errors/rand-list-index-fixed-by-with, tests/samples/7_9_Collections/lists/test_list_rand_index_random, test_list_rand_index_expression, test_list_rand_default_index, test_list_rand_default_if_index
  - Notes: The message starts with the file, line and column of the path. Whether an index selects an element may depend on the values of a draw, whatever the index is (`l[5]`, `l[k]`, `l[x]`, `l[idx[x]]`, `l[nl[x] + 1]`, `l[f(x)]`, `ps[x].sl[2]`, `foreach (e : ps[x].sl)`), so an element past the end makes the draw fail and the solver draws again; this holds also for the attribute of a default value constraint and for the condition of an `if` around one (a condition on a random field, which rule f) of 13.1.11 forbids, see the default constraint entries). The solution therefore has every index in range. The error is reported when every draw of `-solver propagate`, which the default solver runs before it gives up, has met an element past the end, also in a draw that other constraints reject or that empties a domain: no draw put the element in range. This is so for a constant index, for an index that the constraints keep past the end (tests/errors/rand-list-index-never-in-range) or that the `with` block of a traversal fixes there (tests/errors/rand-list-index-fixed-by-with), and also, as a rule, for a legal model with a wide random index that no constraint bounds, e.g. `rand bit[16] x` or `rand int x` with `l[x] == 5` on a list of 2 elements: nothing narrows the index to the size of the list, so the draws run out before one selects an element. Bound such an index with a constraint, `x < 2` here (a `rand` list's `size()` is allowed only inside a `foreach` constraint on the list, so the bound is a number). When some draw meets no element past the end, the solve ends in `randomize fail` or OVERCONSTRAINT as for any constraint that cannot hold. The left operand of `&&` or `||` guards an index in the right one (8.4.4): `x >= 2 || l[x] == 5` on a `rand` list of 2 elements has its solutions with `x >= 2`, where the element is not evaluated (tests/issues/100). Before the error the default solver makes all its draws, and then those of `-solver propagate`: for tests/errors/rand-list-element-missing the error comes 0.1 to 0.2 s later than an error at the first evaluation would, and later for a model with more constraints to evaluate in each draw. An index out of range on a list that the solve does not randomize stops with `[ListInst] '...'index 'N' is out of range.`, and on an array with `[ArrayInst] '...'index 'N' is out of range.`, also when the index is random and only the value of a draw is past the end, so a model that indexes a `rand` array, or a list or array without `rand`, with a random index can stop with it on some seeds. A guard in the same constraint avoids that, `x < 2 && l[x] == 2` (tests/issues/100); a bound in a constraint of its own, `constraint x < 2; constraint l[x] == 2;`, does not, as each constraint is evaluated on the values of the draw. A member constraint of an action on an element of a sub-action's list, `constraint a.lst[0] == yy;` (Example 174), is unsupported, as such a constraint on any field of an action handle is: it stops with `[PSSMemberPathElemExpression] a.lst is not defined.`

- **Constraining `comp` of a traversed action**: 🟢 supported
  - LRM: 8.5.3, 8.5.9, 11.3.1.1 f), 13.4.5
  - Message: `[PSS 3.1 Section 8.5.3] '==' compares the comp of '...', a reference to component type '...', with '...', an instance of '...'; a component reference is compared only with an instance or a reference of its type: '...'` (also `'!='`, `with '...', which is neither a component instance nor a component reference; ...`, and `'==' compares the comp of '...' with the comp of '...', references to different component types: '...'`); `[PSS 3.1 Section 8.5.9] 'in' compares the comp of '...', a reference to component type '...', with '...', an instance of '...'; an element of the right-hand side of 'in' has a type compatible with the left-hand side, for a component reference an instance or a reference of its type (PSS 3.1 Section 8.5.3): '...'` (also `which is neither a component instance nor a component reference`); `[OVERCONSTRAINT] '...' is over-constrained; the candidates are the instances of '...' in the subtree of '...' (PSS 3.1 Section 11.3.1.1 f)): ...`
  - Test: tests/samples/test_pss3.1_example143_name_resolution_inside_with_constraint_block, tests/samples/11_3_1_Action_traversal_statement/test_comp_context_constrained, test_comp_context_nested, test_comp_context_array, test_comp_context_in, test_comp_context_keep, test_comp_context_other_handle, tests/errors/comp-compare-wrong-type, tests/errors/comp-compare-non-reference, tests/errors/comp-outside-subtree, tests/errors/comp-other-handle-empty
  - Notes: `comp == <path>`, `comp != <path>` and `comp in [<path>, ...]` (also with a value list literal, `{...}`), in an in-line `with` constraint or a member constraint of the action, with `comp` on either side of `==` and `!=`, restrict the instances the context is chosen from, and with `-info` the line `comp domain: { ... }` lists the instances left, in the order of the candidates, by their full paths. The comp of a handle traversed earlier, as in `with { g.comp == comp; }`, is a value there, as an instance path is: the constraint restricts the comp of the action traversed. A constraint that reads a field or calls a function through comp together with a random field (`if (comp.tag == 1) { v == 0; }`) is solved with the context fixed, and when it cannot hold with that context the next instance is taken (see the `comp` entry). The value compared with comp is an instance or a reference of the same component type; another type, also the comp of an action of another component type, or a value of no component type, such as an integer, is the first Message, which starts with the file, line and column of the comp path; an element of `in` likewise gets the 8.5.9 Message. The literal `null` is not supported (`Syntax is not yet supported: 'null'`). A negated comparison, `!(comp in [...])` or `!(comp == ...)`, restricts the instances as the others do (tests/issues/114). A constraint that leaves no instance to draw, such as an instance outside the subtree the context is drawn from, stops with the OVERCONSTRAINT Message, which names the comp constrained and the instances of the type in that subtree. When the type has two or more instances in the subtree, constraints on comp that no instance meets together (`comp == pss_top.s1; comp.tag == 2;` with `s1.tag` 1) stop with the OVERCONSTRAINT Message. A constraint of an action on the comp of its sub-action handle is not supported (see the next entry).

- **A member constraint of an action on the `comp` of a sub-action handle, e.g. `constraint { h.comp == this.comp.s2; }`**: 🔴 unsupported
  - LRM: 11.3.1.1 f), 13.4.5, 13.1.4
  - Message: `[UNSUPPORTED] constraint on the comp of action handle '...' before '...' is traversed, where its component context is chosen (PSS 3.1 Sections 11.3.1.1 f), 13.4.5) is not yet supported: '...'`
  - Test: tests/errors/comp-sub-action-constraint, tests/errors/comp-with-before-traversal
  - Notes: The context of a sub-action is drawn when the sub-action is traversed, after the solve of the action that traverses it; a constraint of that action on the comp of the handle would have to be carried into that draw. The message starts with the file, line and column of the path. An in-line constraint of a traversal in front of `h` that reads `h.comp` is illegal, since a sub-action named in an in-line constraint "shall have already been traversed in the activity" (13.1.4, Example 142); it stops with `[PSS 3.1 Section 13.1.4] A sub-action named in an in-line constraint, other than the one traversed, shall have already been traversed in the activity: '...' is read before '...' is traversed`, with the location of the path, also when a `select` skipped the traversal of `h`. Another field of `h` read there stops with `[PSSMemberPathElemExpression] h.<field> is not defined.` An in-line constraint after the traversal of `h` reads the context `h` was given. A post_solve block of the traversing action, which runs before its sub-actions are traversed (13.4.12 a)), that reads `h.comp` stops with `[PSS 3.1 Section 11.3.1.1 (a)] An action handle is uninitialized until it is first traversed, where its component context is chosen (PSS 3.1 Section 11.3.1.1 f)): '...' is read before '...' is traversed`, with the location of the path (tests/errors/comp-read-before-traversal); in pre_solve the read stops with the message of the pre_solve entry. An activity statement after the traversal of `h`, and a template of the traversing action, read the context `h` was given.

- **`exec pre_solve` and `exec post_solve` in actions**: 🟢 supported
  - LRM: 13.4.12
  - Message: `[PSS 3.1 Section 13.4.12] pre_solve cannot access the input '...', a handle-type field that is null until the solve` (also `the output`, `the action handle`)
  - Test: tests/samples/test_if_constraint_item, tests/samples/test_pre_solve_initial_value, tests/samples/7_9_Collections/lists/test_list_rand_pre_solve_assign, tests/errors/pre-solve-input-handle, tests/errors/pre-solve-input-handle-this
  - Notes: A random plain-data field read in pre_solve gives its initial value; the solve then selects its value. pre_solve cannot access an input, an output or an action handle of the action, nor their fields, also through `this` (`this.i.v`), as the LRM requires; the message starts with the file, line and column of the path and is reported when the statement runs. An element of an action handle array read in pre_solve (`h[0].x`) stops with the message of an undefined name instead. An assignment to a random field in pre_solve prints a PSS-WARNING, as the solve overwrites it, also to an element of a `rand` list; an assignment to a whole `rand` list, `l = {0, 0};`, sets the size the solve keeps and prints none. When several blocks of one kind are declared, they run as one block, in source order (20.1.1 d), tests/samples/test_exec_blocks_same_kind).

## Coverage

- **`covergroup` declaration**: 🔴 unsupported
  - LRM: 15.1
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitCovergroup_declaration(): Syntax is not yet supported: '...'`

- **`monitor` and `abstract monitor` declarations**: 🔴 unsupported
  - LRM: 16.1, 16.3
  - Message: `[UNSUPPORTED] monitor declaration (PSS 3.1 Section 16.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-monitor
  - Notes: The message starts with the file, line and column of `monitor`. An `abstract monitor` prints `abstract monitor declaration` and starts at `abstract`. Outside a component only an `abstract monitor` may be declared (Annex B.1); a `monitor` there, as in Example 71, is a syntax error, and PSSGen stops reading the file at it with the warning `[SYNTAX] ... text after the last declaration is ignored`, as for an `action` there, so the rest of the file is not read. `monitor` as the type category of a template type parameter, e.g. `struct s_t <monitor M> { }`, prints `[UNSUPPORTED] type category monitor (PSS 3.1 Section 10.3.2) is not yet supported: 'monitor'`; `extend monitor` gets the message of `extend`. Constructs inside a monitor are not reported separately. A monitor activity takes the statements of Syntax 75, `select` and `super;` included, and a traversal in it takes its in-line constraint in the form of Syntax 76 and 83, `r with {...}`, as well as `r with {...};`. `eventually s` is accepted with and without the `;` of Syntax 79, which Examples 222 and 226 leave out.

- **`cover` statement, `cover m;` and `cover { ... }`, with or without a label**: 🔴 unsupported
  - LRM: 16.1
  - Message: `[UNSUPPORTED] cover statement (PSS 3.1 Section 16.1) is not yet supported: '...'`
  - Test: tests/errors/lrm30-cover
  - Notes: The message starts with the file, line and column of the label, or of `cover` when there is none.

## Type Inheritance, Extension And Overrides

- **Base type `: base` of a component, action, struct, flow object or resource**: 🔴 unsupported
  - LRM: 17.1
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitComponent_super_spec(): Syntax is not yet supported: ':...'`, with `visitAction_super_spec()` or `visitStruct_super_spec()` for an action or a struct
  - Test: tests/errors/inheritance, tests/errors/inheritance-action
  - Notes: Flow objects and resources use the struct message.

- **`super.x` in an expression or in a template `{{super.x}}`**: 🔴 unsupported
  - LRM: 17.1
  - Message: `PSSGenVisitor.visitRef_path()`: `super in ref_path is not implemented`
  - Notes: In a template the message comes while the output file is written.

- **`extend` of any type, enum extension included**: 🔴 unsupported
  - LRM: 17.2
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitExtend_stmt(): Syntax is not yet supported: '...'`

- **`override` block**: 🔴 unsupported
  - LRM: 17.5
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitOverride_declaration(): Syntax is not yet supported: '...'`

> [!WARNING]
> **Access modifiers `public`, `protected` and `private` of an attribute, and the block modifiers `private:`, `protected:` and `public:`**: 🟡 partial
> - LRM: 17.4
> - Test: tests/samples/17_4_Access_protection/test_modifiers_ignored
> - Notes: Read in a struct, an action and a component, and not enforced: every attribute is accessible from any element, as if it were public. A read or a constraint of a `private` or `protected` attribute outside the element that declares it, which 17.4 b) and c) do not allow, is accepted, and nothing is reported.

## Source Organization

- **Several input files; file list `-f`; library directory `-y`**: 🟢 supported
  - LRM: 18
  - Test: tests/samples/test_filelist

- **Enums, structs and functions declared outside any component**: 🟢 supported
  - LRM: 18
  - Test: tests/samples/test_pss3.1_example298_parameter_passing_semantics

- **`static const` field of a component, action or struct; `const` field of a package; read by name inside the type or a type nested in it, or as `T::name`, `pkg::name`**: 🟢 supported
  - LRM: 7.1.1, 7.9.4, 18.1.1, 18.3, 20.3.2, 20.7.3
  - Message: `[PSS 3.1 Section 20.7.3] A static constant is never assigned: '...' writes static const '...'` (also `writes an element of static const`, `writes a field of static const`); `[PSS 3.1 Section 20.7.3] A static constant is never modified: '...' modifies static const '...'`, through a parameter followed by `, passed to '...' by handle (PSS 3.1 Section 20.3.2)`; `[PSS 3.1 Section 7.9.4] A key that a map does not hold references no element: '...' on static const '...'`. When the root component has a field with the constant's name, each message ends in `; the component field of the same name is 'pss_top.<name>'`.
  - Test: tests/samples/test_static_const, tests/samples/18_1_1_Package_declarations/test_const_read_only_uses, tests/errors/const-assign, tests/errors/const-compound-assign, tests/errors/const-bit-select-assign, tests/errors/const-part-select-assign, tests/errors/const-map-index-assign, tests/errors/const-struct-field-assign, tests/errors/const-map-insert, tests/errors/const-list-shuffle, tests/errors/const-write-through-parameter, tests/errors/const-write-in-init-down, tests/errors/const-write-in-const-init, tests/errors/const-map-missing-key, tests/errors/const-same-name-field-hint, tests/issues/78, src/test/java/pssgen/inst/ConstWriteTest.java
  - Notes: The value is the initializer's, which may name enum items and other constants and call pure functions (see the next entry). The qualified forms `T::name`, `pkg::name` and `::pkg::name`, and a qualified call `pkg::f()`, are found from every procedural statement, also one nested in the body of a `repeat`, `while`, `foreach`, `if` or block (`repeat (2) { x = p::Q; }`, tests/issues/78). In a component or action it is also readable through an instance, e.g. `comp.name`, with the same value (for `comp`, see the entry on a static constant of a component read through `comp`). A constant is never written, in any exec block or function: no assignment or compound assignment to it, to a bit-select, an element or a field of it at any depth; no method that changes a collection (`clear`, `delete`, `insert`, `pop_back`, `pop_front`, `push_back`, `push_front`, `shuffle`) on it or on a collection in it; none of these through an aggregate function parameter, which is passed by handle; no element access with a key a constant map does not hold, read or write. Every read is legal, and a copy of a constant in a local or a field is no constant and may be changed, as may the collection `keys()`, `values()`, `to_list()` or `to_set()` returns. The 2.0 LRM has no sentence that forbids the write; 3.1 20.7.3 lists what an assignment may set, which a constant is not, and 20.2.3 shows such a write as an error. A foreach iterator still reports `[] ... is read-only`.

- **Static const initializer that calls a pure function, e.g. `static const set<string> S = mk_set({"a", "b"});`**: 🟢 supported
  - LRM: 8.2, 19.1.2, 20.2.6
  - Message: `[PSS 3.1 Section 8.2] A constant expression calls only pure functions: '...' calls '...', which is not declared pure (PSS 3.1 Section 20.2.6)`; `[PSS 3.1 Section 8.2] A constant expression reads only constants, enum items and function arguments: '...' reads '...' in '...'`; `[PSS 3.1 Section 8.2] A constant expression has no random values: '...' calls 'shuffle()' in '...'`; `[PSS 3.1 Section 18.2] A constant cannot depend on itself: '...' -> f() -> B -> A`; `[PSS 3.1 Section 20.3.1] A constant expression cannot call a target function: '...' calls '...'; static const initializers are evaluated at elaboration (PSS 3.1 Section 19.1.2)`; `[PSS 3.1 Section 8.2] A constant expression cannot call a component function: '...' calls '...', which needs a component instance`
  - Test: tests/samples/8_2_Constant_expressions, tests/errors/const-init-not-pure, tests/errors/const-init-reads-pss-top, tests/errors/const-init-reads-comp, tests/errors/const-init-random, tests/errors/const-init-cycle, tests/errors/const-self-reference, tests/errors/const-init-target-function, tests/errors/const-init-component-function, tests/errors/const-init-error-inside
  - Notes: The function is found from the constant's scope outward, in the enclosing packages and the unnamed global package, or by `pkg::f`; its arguments are constant expressions. The function the initializer calls must be declared `pure`; the functions it calls in turn need not be, as the LRM declares purity per function. Inside the function body the names are its parameters and locals, static consts, enum items and package functions; `pss_top`, `comp`, `this` and component or action fields are not visible, and the function cannot draw random values, so the value does not depend on where or when the constant is first read. Reading a static const in a pure function is an interpretation: the LRM says the return value depends only on the parameters, and a static const has the same value at every call. A `solve` or unqualified function may be called, a `target` function or a component function not. A constant is evaluated once per run, when it is first read. Another error raised while the constant is evaluated keeps its ID and gets ` (while evaluating static const '...')` appended.

> [!WARNING]
> **Constant referenced in an initializer before its declaration, `const int A = B + 1; const int B = 2;`**: 🟡 partial
> - LRM: 18.2 c), 19.1.2
> - Test: tests/samples/8_2_Constant_expressions/test_const_init_chain
> - Notes: Accepted, although the LRM allows a reference only after the declaration: a constant is evaluated when it is first read, so the order of the declarations, also across files, does not matter. A constant that depends on itself is reported (see the previous entry).

> [!WARNING]
> **Static constant of a component read through `comp`, e.g. `comp.K`**: 🟡 partial
> - LRM: 9.1.4.1 f)
> - Test: tests/samples/18_1_1_Package_declarations/test_const_read_only_uses
> - Notes: PSSGen extension that is not reported: "It shall be illegal to access static component members using the comp handle" (9.1.4.1 f)). PSSGen reads the constant through `comp`, with the value that its name or `T::K` gives: with `static const int CK = 9`, `CK + comp.CK` is 18 (r11 of the test).

> [!WARNING]
> **Aggregate constant or aggregate literal passed to a function parameter without `const`**: 🟡 partial
> - LRM: 20.2.3, 20.3.2
> - Test: tests/samples/18_1_1_Package_declarations/test_const_read_only_uses, tests/samples/20_3_2_Parameter_passing_semantics/test_aggregate_parameter_temporary, tests/errors/const-write-through-parameter
> - Notes: 20.2.3 passes a constant of an aggregate type, and an aggregate literal, only to a parameter with the `const` qualifier, which PSSGen does not support (see Exec Blocks, Functions And Procedural Statements). PSSGen accepts both as the argument of a parameter without it, and reports nothing at the call: `sum_list(cfg_pkg::L)` with the constant list `L` and the parameter `list<int> l` returns the sum (r8 of test_const_read_only_uses). A function that writes through the parameter stops with the message of the `static const` entry when the argument is a constant (tests/errors/const-write-through-parameter); a literal is passed as a temporary, which the function may change (test_aggregate_parameter_temporary).

> [!WARNING]
> **Wildcard import `import p::*;` of a package's constants and enum items into a package or component**: 🟡 partial
> - LRM: 18.1.3, 18.3
> - Test: tests/samples/18_3_Name_resolution/test_package_function_imported_names, tests/errors/package-import-not-transitive, tests/errors/package-import-ambiguous, tests/samples/test_import_precedence, tests/samples/18_1_3_Referencing_package_members/test_import_scope
> - Notes: A bare name finds a static constant or enum item of a wildcard-imported package after the importing package's or component's own members, and before the enclosing packages (18.3 b) 4), c) 2)). Imports are not transitive, and a name that two wildcard-imported packages declare is imported from neither and is reported as not defined (18.1.3). The LRM limits the effect of an import to the lexical scope it appears in (18.1.3): an import in a package declaration statement to that statement, and an import in the global scope of a source file to that file. PSSGen merges the statements of one package, so an import in one of them applies to all, in every file; and it reads all source files into one global scope, so an import in the global scope of one file applies to the global scope of every file of the run. Neither is reported (test_import_scope).

- **Package alias `import p as pp;` in a package or component**: 🟢 supported
  - LRM: 18.1.4, 18.3
  - Message: `[PSS 3.1 Section 18.1.4] a package alias shall not have the name of a package of its namespace, '...': '...'`; `[PSS 3.1 Section 18.1.4] two package aliases of one scope shall not have the same name '...': '...'`
  - Test: tests/samples/test_import_alias, tests/samples/18_3_Name_resolution/test_package_alias_after_members, tests/errors/package-alias-package-name, tests/errors/package-alias-twice
  - Notes: `pp::x` names `x` of package `p`, for functions, types, enum items and constants. Rejected, as the LRM requires: an alias with the name of a package that this or an earlier source file adds to the same namespace, and two aliases of one name in one package declaration statement, component or file top level. A package of the alias's name that a later file adds is legal, and a qualified name finds it before the alias, as the members of a package are searched before its aliases (18.3 c) 1) before 2) i)). Each message starts with the file, line and column of `import`. As for the wildcard import, PSSGen merges the statements of one package, so an alias of one of them is seen in all.

- **Field whose type name resolves to a package**: 🔴 unsupported
  - LRM: 18.1
  - Message: `PSSModel.declInst()`: `PSSPackageModel::declInst is not implemented`
  - Notes: Not legal PSS.

- **`compile if`, with or without `else`, in every scope**: 🔴 unsupported
  - LRM: 19.2
  - Message: `[UNSUPPORTED] compile if in a package (PSS 3.1 Section 19.2) is not yet supported: '...'`; for the other scopes `in an action`, `in a component`, `in a struct`, `in a procedural block`, `in a constraint`, `in a covergroup`, `in an annotation` in place of `in a package`
  - Test: tests/errors/lrm30-compile-if-package, tests/errors/lrm30-compile-if-action, tests/errors/lrm30-compile-if-component, tests/errors/lrm30-compile-if-struct, tests/errors/lrm30-compile-if-procedural, tests/errors/lrm30-compile-if-constraint, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: PSSGen does not evaluate the condition, and only the branch it selects may be read (19.1.2), so every `compile if` stops the run, also one whose condition is constant. The message starts with the file, line and column of `compile`. A `compile if` at the top level of a file is one in the unnamed global package. One in a covergroup declaration, an override block or a monitor is reported with that construct only, as these are rejected as a whole; one in an in-line covergroup of an action or struct is reported `in a covergroup`, one in an annotation type `in an annotation`. The single-item branch of PSS 2.0, without braces, parses and is reported the same way in packages, actions, components and structs.

- **`compile has`**: 🔴 unsupported
  - LRM: 19.3
  - Message: `[UNSUPPORTED] PSSGenVisitor.visitPrimary(): Syntax is not yet supported: '...'`

## Exec Blocks, Functions And Procedural Statements

- **`exec init_down` and `exec init_up` in components**: 🟢 supported
  - LRM: 20.1.2
  - Test: tests/samples/test_comp_init

- **`exec init`**: 🔴 unsupported
  - LRM: 20.1.1
  - Message: `[PSS 3.1 Section 20.1.1] exec init is not a PSS 3.1 exec kind; use exec init_up: '...'`
  - Test: tests/errors/lrm31-exec-init, tests/errors/lrm31-exec-init-target
  - Notes: PSS 3.1 has no exec kind `init`; earlier editions kept it as a deprecated alias of `init_up`. The message starts with the file, line and column of `exec`; it is the same in a component, an action and a struct, and for a target-template `exec init L = "...";`.

- **`exec run_start`, `exec run_end`, procedural or target-template, in any type**: 🔴 unsupported
  - LRM: 20.1.2
  - Message: `[UNSUPPORTED] exec run_start (PSS 3.1 Section 20.1.2) is not yet supported: '...'`, `[UNSUPPORTED] exec run_end (PSS 3.1 Section 20.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-run-start, tests/errors/lrm31-run-start-template, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: In a component, an action, a struct and a flow or resource object, where PSS 3.1 allows them. The message starts with the file, line and column of `exec`.

- **`exec pre_body`**: 🔴 unsupported
  - LRM: 20.1.2
  - Message: `[UNSUPPORTED] exec pre_body (PSS 3.1 Section 20.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm30-pre-body
  - Notes: The message starts with the file, line and column of `exec`. A target-template `exec pre_body L = "...";` is an error (see the entry on the form of an exec block).

- **`exec pre_solve`, `exec post_solve`, `exec header`, `exec declaration` in a `struct`, `buffer`, `stream`, `state` or `resource`**: 🔴 unsupported
  - LRM: 20.1.2
  - Message: `[UNSUPPORTED] exec <kind> in a struct or flow/resource object type (PSS 3.1 Section 20.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-struct-exec, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: `<kind>` is the exec kind, e.g. `exec pre_solve in a struct or flow/resource object type`, for a procedural `pre_solve` or `post_solve` block and a target-template `header` or `declaration` block. The message starts with the file, line and column of `exec`. `exec pre_body`, `exec run_start` and `exec run_end` keep their own messages, and `exec init` gets that of `exec init`. A procedural `exec header` or `exec declaration` and a target-template block of a solve kind are errors (see the entry on the form of an exec block). The other kinds are not valid in these types (20.1.2): a procedural `exec body` prints `[ACTION] body is only valid in action`, a procedural `exec init_down` or `exec init_up` prints `[ACTION] <kind> is only valid in component`.

- **Target exec block in a component: `exec header`, `exec declaration`**: 🔴 unsupported
  - LRM: 20.1.2, B.8
  - Message: `[UNSUPPORTED] target exec block in a component (PSS 3.1 Section 20.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-component-target-exec, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: PSS 3.1 makes `header`, `declaration`, `run_start` and `run_end` exec blocks valid in a component type, `header` and `declaration` only as target templates (20.1.2), and Example 309 declares an `exec file` in a component. Annex B.8 lists only the procedural exec block as a component item; PSSGen also reads the target-template block and `exec file` there, as Section 20 uses them. The message starts with the file, line and column of `exec`. `exec run_start`, `exec run_end` and `exec file` keep their own messages. A procedural `exec header` or `exec declaration` and a target-template `exec init_down` or `exec init_up` are errors (see the entry on the form of an exec block). `exec body`, which 20.1.2 does not allow in a component, prints `[ACTION] body is only valid in action`, procedural or target-template, and so do a procedural `exec pre_solve` and `exec post_solve`.

- **Form of an exec block: `exec header` and `exec declaration` only as target templates, a target template only of a target exec kind**: 🟢 supported
  - LRM: 20.1.2, 20.5
  - Message: `[PSS 3.1 Section 20.1.2] <file>:<line>:<col>: exec header and declaration blocks shall only be specified as target code templates: '...'`; `[PSS 3.1 Section 20.5] <file>:<line>:<col>: A target-template exec block shall be of a target exec kind (body, run_start, run_end, header, declaration): '...'`
  - Test: tests/errors/procedural-header-exec, procedural-header-exec-component, template-solve-exec, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Rejected, as the LRM requires, in every type: a procedural `exec header { ... }` or `exec declaration { ... }` is the first message, a target template of a solve exec kind (`init_down`, `init_up`, `pre_solve`, `post_solve`, `pre_body`), e.g. `exec post_solve C = "...";`, the second, also in a type where the kind is not valid. The message starts with the file, line and column of `exec`.

- **Procedural `exec body { ... }` of an action**: 🔴 unsupported
  - LRM: 20.1.2
  - Message: `[UNSUPPORTED] procedural exec body (PSS 3.1 Section 20.1.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-procedural-exec-body, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The target-template `exec body` is supported (see Target Templates). The message starts with the file, line and column of `exec`. A statement in it that is reported before the model is built, such as `yield;` (tests/errors/lrm30-yield), is reported in its place, and an error in its statements is reported before the block.

- **`super;` in an exec block**: 🔴 unsupported
  - LRM: 20.1.4.2
  - Message: `[UNSUPPORTED] super statement (PSS 3.1 Section 20.1.4.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-super, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: At any depth of a procedural exec block. The message starts with the file, line and column of `super`.

- **`super;` in a function body**: 🟢 supported
  - LRM: 20.1.4.2
  - Message: `[PSS 3.1 Section 20.1.4.2] The "super;" statement shall not be allowed in function bodies: '...'`
  - Test: tests/errors/super-in-function, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: Rejected, as the LRM requires, at any depth of the body. The message starts with the file, line and column of `super`.

> [!WARNING]
> **Native functions: prototype then definition, recursion, default parameter values, `void` calls, `return`**: 🟡 partial
> - LRM: 20.2, 20.3
> - Message: `[PSS 3.1 Section 20.2] Function ... is already defined.`; `[PSS 3.1 Section 20.2.2] In the declaration of native functions and target-template functions, direction modifiers shall not be used.`; `[PSS 3.1 Section 20.2.4 (c)] The default value of parameter '...' in the redeclaration of function '...' shall be equal to the original one`; `[PSS 3.1 Section 20.2.4 (c)] The default value of parameter '...' in the redeclaration of function '...' may only be specified when a previous declaration specifies one`
> - Test: tests/samples/test_native_functions, tests/errors/function-defined-twice, tests/errors/function-direction-native, tests/errors/default-redeclaration-differs, tests/errors/default-redeclaration-differs-uncalled, tests/errors/default-redeclaration-differs-constant, tests/errors/default-redeclaration-differs-typed, tests/errors/default-redeclaration-differs-before-store, tests/errors/default-redeclaration-differs-before-store-constant, tests/errors/default-redeclaration-without-original, tests/samples/20_2_4_Default_parameter_values/test_redeclaration_equal, tests/samples/20_2_4_Default_parameter_values/test_redeclaration_constant, tests/samples/20_2_4_Default_parameter_values/test_redeclaration_typed
> - Notes: A model holds one definition of a function (20.2); a second one in the same package or component is the first message. A default parameter value given again in a redeclaration of a function, the definition after a prototype included, shall be equal to the original one (20.2.4 c)). Each default is evaluated as the source of an assignment to the type of its parameter (8.7.2, Table 23), and PSSGen compares the two values that this gives as they are before the store, not as the store converts them; values that differ are the third message. So two defaults written alike or numbers of the same value, e.g. `16` and `'h10`, are equal; for a `bit[4]` parameter `(4'hF + 4'h1) >> 1` and `0` are equal, the sum being 0 at 4 bits (k in test_redeclaration_typed), and `8` and `(4'hF + 4'h1) >> 1` differ (tests/errors/default-redeclaration-differs-typed); for a `bit[8]` parameter `256` and `0` differ although the store would give the parameter 0 from either (tests/errors/default-redeclaration-differs-before-store). A default for a parameter whose original declaration has none is the fourth message. Only two defaults whose text differs are compared. Two that the declaration can evaluate are compared at the redeclaration, whether or not a call uses them (tests/errors/default-redeclaration-differs-uncalled). A default that holds a path or a call (a named constant, an enum item, a function call) is evaluated only at a call: PSSGen compares the two defaults at each call that uses the default, and not when no call uses it, so a redeclaration that 20.2.4 c) makes illegal passes when every call gives the argument (ud in test_redeclaration_typed; test_redeclaration_constant, test_redeclaration_typed, tests/errors/default-redeclaration-differs-constant, tests/errors/default-redeclaration-differs-before-store-constant; no test covers an enum item or a function call). A parameter direction (`input`, `output`, `inout`) is the second message, in a definition and in a declaration, also one whose definition has no directions (20.3.2): only an imported function may have them (20.2.2), and PSSGen does not implement imported functions. An unqualified call in an action names a function of the action's own component and runs on its `comp`, then a function of the enclosing scopes and imported packages; an action or other member of the same name is passed over (18.3 b), 20.2.1.1 d); tests/samples/test_comp_unqualified_call).

> [!WARNING]
> **Default parameter value that names a member of the scope that declares the function, e.g. `function int f(e x = A, int y = one(), int z = K)` in a package with the enum item `A`, the pure function `one` and the constant `K`**: 🟡 partial
> - LRM: 20.2.4, 18.3, 8.2
> - Message: `[PSS 3.1 Section 18.3] The default value of parameter '...' of function '...' names '...', which is not defined where the function is declared; a name in a default parameter value is resolved in the scope that declares the function`; `[PSS 3.1 Section 18.3] The default value of parameter '...' of function '...' reads the parameter '...'; a default parameter value is a constant expression (PSS 3.1 Section 20.2.4 a))`
> - Test: tests/issues/93, tests/errors/function-default-caller-field, tests/errors/function-default-reads-parameter, tests/errors/function-default-comp
> - Notes: A default is evaluated at each call that uses it, and a name in it is resolved in the scope that declares the function, as a name in the body of the function is: an enum item of the type of the parameter, a constant or a function of the package or of the component of the function, written without the name of that scope. What the caller declares is not in that scope: a constant of the same name in the component of the caller, or a field of the calling action, is not read (fk and cfun in tests/issues/93), and a name that only the caller declares is the first message. A parameter of the function is not visible in a default either; a default that names one is the second message, unless the scope that declares the function has a member of that name, which is then read (fs in tests/issues/93). Both messages start with the file, line and column of the call. `comp` in a default stops with `The reference "comp" should be used in an action.`, also when an action calls the function (tests/errors/function-default-comp). Not checked: that the default is a constant expression in other respects (20.2.4 a), 8.2). A default may call a function that is not declared `pure`, and a default of a function of a component may read a non-static field of that component.

- **Function calls or action traversals nested deeper than the stack of the Java VM holds, e.g. a recursion without end: `function int f(int n) { return f(n + 1); }`, `action A { activity { do A; } }`**: 🔴 unsupported
  - LRM: 20.2.7, 11.3.1
  - Message: `[STACK] <file>:<line>:<col>: The call of function '...' uses up the stack of the Java VM (open function calls: <n>, open traversals of sub-actions: <n>); a recursion that ends needs a larger stack (java -Xss<size>)`; `[STACK] The traversal of action '...' uses up the stack of the Java VM (open function calls: <n>, open traversals of sub-actions: <n>); a recursion that ends needs a larger stack (java -Xss<size>)`
  - Test: tests/errors/recursion-function-endless, tests/errors/recursion-function-mutual, tests/errors/recursion-function-constraint, tests/errors/recursion-function-below-action, tests/errors/recursion-function-default, tests/errors/recursion-action-endless, tests/issues/105, src/test/java/pssgen/cli/StackEndTest.java
  - Notes: "Recursive function calls are allowed" (20.2.7), and PSSGen lets the activity of an action traverse that action. A recursion that ends runs to its end: 201 nested calls of a function and 21 traversals of an action one inside the other in tests/issues/105. PSSGen evaluates a call inside the call that makes it and traverses a sub-action inside the traversal of its parent, on the stack of the Java VM, and sets no limit of its own, so the nesting ends where that stack does. With the default stack that is some hundreds of function calls or about a thousand traversals; the number depends on the model, on the Java VM and on the run. A deeper recursion that ends needs a larger stack, which the option `-Xss` of `java` gives, e.g. `java -Xss16m -classpath ... PSSGenMain ...`. A recursion without end stops with the Message at any stack size, also when a constraint makes the call: the solve does not draw again (tests/errors/recursion-function-constraint). The message names the innermost function call that recorded the end of the stack, with the file, line and column of that call, or else the innermost such traversal of a sub-action, which has no location. A call is open from the evaluation of the default values of its parameters on, so a default value that calls its own function without end is named the same way (tests/errors/recursion-function-default). The named construct need not be the one that recurses: the two numbers, the function calls and the traversals of sub-actions open at that point, show which kind nests (tests/errors/recursion-function-below-action). They differ from run to run, and they are lower bounds, as a call or traversal next to the end of the stack may have no room left to record itself. Two functions that call each other are named by whichever call is innermost (tests/errors/recursion-function-mutual). A stack that runs out with no function call and no traversal of a sub-action open ends with the Java exception `java.lang.StackOverflowError` and its stack trace, e.g. for a component that instantiates itself, `component c { c sub; }`, which 9.1.4.1 a) forbids; no test covers it.

- **`static` function; `target` or `solve` on a function declaration without a body; `const` parameter**: 🔴 unsupported
  - LRM: 20.2, 20.2.1.3, 20.2.3
  - Message: `[UNSUPPORTED] static function (PSS 3.1 Section 20.2) is not yet supported: '...'`, `[UNSUPPORTED] platform qualifier on a function declaration (PSS 3.1 Section 20.2.1.3) is not yet supported: '...'`, `[UNSUPPORTED] const parameter (PSS 3.1 Section 20.2.3) is not yet supported: '...'`
  - Test: tests/errors/lrm30-function-qualifiers
  - Notes: `static` on a function definition, a declaration, an imported function and a target-template function. The message starts with the file, line and column of the function, or of `const` for a parameter. A function definition with `target` or `solve` is supported (20.2.1.3).

- **A name in a function of a package or of the unnamed global package**: 🟢 supported
  - LRM: 18.3
  - Message: `[PSSMemberPathElemExpression] ... is not defined; the component field is 'pss_top.<path>', which a package function names by that path (PSS 3.1 Section 18.3 c))`, for a static constant of the component `... is not defined; the static const is 'pss_top::<name>', which a package function names by that path (PSS 3.1 Section 18.3 c))`
  - Test: tests/samples/18_3_Name_resolution/test_package_function_names, tests/samples/18_3_Name_resolution/test_package_function_imported_names, tests/errors/package-function-component-field, tests/errors/package-function-component-static-const, tests/errors/package-function-const-same-name, src/test/java/pssgen/inst/NameResolutionTest.java
  - Notes: A bare name resolves in the function's parameters and locals, then in the packages: static consts, enum items and functions (18.3 c)), also those of a package wildcard-imported into the function's package (see the wildcard import entry), wherever the function is called from. The fields of the component of the calling action are not visible, so a component field never hides a package constant of the same name; the function reaches the field by its path from `pss_top` (see Components And Actions) or through a component reference parameter. When the calling action's component or the root component has a data field of the name, the message names it. A function of a component still sees the fields of its component.

- **`pure` functions, also without parameters and with parameters that have no direction**: 🟢 supported
  - LRM: 20.2.6, 20.3.2
  - Message: `[PSS 3.1 Section 20.2.6 (a)] Only non-void functions with no output or inout parameters may be declared pure.`
  - Test: tests/samples/20_2_6_Pure_functions, tests/errors/pure-void-function
  - Notes: A parameter without a direction is an input. A definition may omit `pure` when the declaration has it, and the function stays pure (20.2.6 b), tests/samples/20_2_6_Pure_functions/test_pure_omitted_in_definition). That the body has no side effects is not checked, as the LRM does not require it; only a static const initializer has to call a pure function.

- **`ref action`, `ref component`, `struct` parameters; aggregates passed by handle; struct and collection return values**: 🟢 supported
  - LRM: 20.2.2, 20.3.2, 7.12.1
  - Message: `[PSS 3.1 Section 20.3.2] the argument '...' of type '...' is passed as a handle to the parameter '...' of type '...' of function '...', and a collection is not cast: declare the argument with the type of the parameter`
  - Test: tests/samples/test_ref_function_parameters, tests/samples/20_3_2_Parameter_passing_semantics/test_aggregate_parameter_temporary, test_aggregate_handle_types, tests/issues/81, tests/errors/function-collection-argument-element-type, function-collection-argument-map-value-type
  - Notes: Also tests/samples/test_aggregate_function_parameters. A list, array, set or map variable given to a parameter of a collection type shall have the integer element, key and value types of the parameter, with the same width and signedness, at every level of a nested collection: the function works on the instance of the caller, so no element is converted, and PSS 3.1 has no cast of a collection (7.12.1 a)). A `list<int>` given to a `list<bit[8]>` parameter is the error, with the file, line and column of the call; declare the variable with the type of the parameter, or give the function a parameter of the type of the variable. The LRM states no rule for this case, so the error is PSSGen's reading of 20.3.2 and 8.3. Element types that are not integers (enum, bool, string, struct) are compared as before. An aggregate argument that is a literal or a function result is passed as a handle to a temporary, which the function may assign and change; so may a mutating method called on a function result, e.g. `f().push_back(4)`, which changes a copy.

- **`ref struct` parameter**: 🟢 supported
  - LRM: 20.2.5
  - Message: `[PSS 3.1 Section 20.2.5] In the case of the struct category, the ref modifier shall not be used.`
  - Test: tests/errors/ref-struct-parameter
  - Notes: Rejected, as the LRM requires: PSS 3.1 has no `struct` in `ref_type_category`. A variadic `ref struct ... s` parameter is reported only when the function is called, with the varargs message of 20.2.5.

- **Function parameter of the category `numeric`, `function void f(numeric n)`**: 🔴 unsupported
  - LRM: 20.2.5
  - Message: `[UNSUPPORTED] type category numeric (PSS 3.1 Section 20.2.5) is not yet supported: 'numeric'`
  - Test: tests/errors/lrm31-numeric-parameter
  - Notes: The message starts with the file, line and column of `numeric`. A `ref monitor` parameter prints `[UNSUPPORTED] type category monitor (PSS 3.1 Section 10.3.2)`.

- **Calling a function that has a prototype only (implemented outside PSS)**: 🔴 unsupported
  - LRM: 20.4
  - Message: `PSSFunctionInst.eval()`: `Invocation of an external function is not implemented yet`

- **Exported function `export target function f;` in a package or component**: 🔴 unsupported
  - LRM: 20.4.2
  - Message: `[UNSUPPORTED] exported function (PSS 3.1 Section 20.4.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-export-function
  - Notes: The message starts with the file, line and column of `export`. PSS 3.1 exports to the target only; `export solve function f;` is a parse error.

- **Empty statement `;` in procedural code (e.g. `x = 1;;`, `if (c) ; else x = 1;`, `repeat (2) ;`)**: 🟢 supported
  - LRM: 20.7
  - Test: tests/samples/test_procedural_empty_stmt
  - Notes: It does nothing: in an exec block, a function body or a block it is ignored, and as the statement of an `if`, `else`, loop or `match` choice it is an empty body.

- **Scoped blocks and local variables**: 🟢 supported
  - LRM: 20.7.1, 20.7.2
  - Test: tests/samples/test_proc_stmt_scope

- **`repeat`, `repeat (i : n)`, `repeat ... while`, `while`**: 🟢 supported
  - LRM: 20.7.6, 20.7.7
  - Message: `[PSS 3.1 Section 20.7.6.1 (c)] The index variable '...' of a repeat statement is read-only and shall not be changed within the loop body: '...'`
  - Message: `[PSS 3.1 Section 20.7.6.1] the count '...' of the repeat is ...; it shall be a non-negative integer`
  - Test: tests/samples/test_break, tests/errors/repeat-index-write, procedural-repeat-negative-count
  - Notes: A negative count of `repeat` is an error (20.7.6.1 a)), reported with the file, line and column of the count when the statement is evaluated. An assignment to the index variable of `repeat (i : n)` in the loop body is the error under Message (20.7.6.1 c)); it is reported when the assignment is evaluated. A variable of the same name declared in the body shadows the index (tests/samples/test_repeat_count), and an assignment to it is legal.

- **`foreach`**: 🟢 supported
  - LRM: 20.7.8
  - Test: tests/samples/test_continue, tests/samples/test_foreach_indexed_collection

> [!WARNING]
> **Names in a `foreach` body that never runs**: 🟡 partial
> - LRM: 20.7.8
> - Test: tests/samples/7_9_Collections/sets/test_set_operator_foreach
> - Notes: Undeclared names are not reported while the collection is empty.

- **`if` / `else`, `match`**: 🟢 supported
  - LRM: 20.7.9, 20.7.10
  - Test: tests/samples/test_match

- **`break`, `continue`; either one outside a loop is reported**: 🟢 supported
  - LRM: 20.7.11
  - Test: tests/errors/break-outside-loop

- **`randomize` statement**: 🔴 unsupported
  - LRM: 20.7.12
  - Message: `[UNSUPPORTED] randomize statement (PSS 3.1 Section 20.7.12) is not yet supported: '...'`
  - Test: tests/errors/lrm30-randomize
  - Notes: The message starts with the file, line and column of `randomize`.

- **`yield` statement**: 🔴 unsupported
  - LRM: 20.7.13
  - Message: `[UNSUPPORTED] yield statement (PSS 3.1 Section 20.7.13) is not yet supported: '...'`
  - Test: tests/errors/lrm30-yield
  - Notes: The message starts with the file, line and column of `yield`.

## Target Templates

- **`exec header`, `exec declaration`, `exec body` templates; several blocks of one kind**: 🟢 supported
  - LRM: 20.5
  - Test: tests/samples/test_target_code

- **Mustache in a quoted-string target template, `exec body C = "f({{x}});";`**: 🔴 unsupported
  - LRM: 20.5
  - Message: `[UNSUPPORTED] mustache in a quoted-string target template (PSS 3.1 Section 20.5) is not yet supported: '...'`
  - Test: tests/errors/quoted-template-mustache, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: A quoted-string template is inserted verbatim, as the LRM says (20.5): only a triple-quoted string has special elements (4.7.1). One whose text holds `{{`, also through escape sequences such as `\173`, is reported, as Example 308 of 20.5.4 expects such a mustache to be expanded; write the template as a triple-quoted string, `exec body C = """f({{x}});""";`. The message starts with the file, line and column of the characters that give the `{{` that opens the mustache, found as in a triple-quoted string (see Lexical Conventions), or, when no `}}` follows, the last `{{` of the first run of braces, and quotes them as written, up to the `}}` that ends the mustache or to the end of the string. The quoted templates of tests/samples/4_7_String_literals pin the verbatim copy.

- **`exec file`, with a quoted or a triple-quoted file name**: 🔴 unsupported
  - LRM: 20.5.2
  - Message: `[UNSUPPORTED] exec file (PSS 3.1 Section 20.5.2) is not yet supported: '...'`
  - Test: tests/errors/lrm31-exec-file, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: In every type, a component included. The message starts with the file, line and column of `exec`.

- **`{{field}}`, `{{a.b.c}}`, `{{comp.x}}`, `{{a[0]}}` for int, bit, bool and string fields, and a call with no arguments, `{{l.size()}}`, `{{f()}}`**: 🟢 supported
  - LRM: 4.7.1.1, 20.5.3
  - Test: tests/samples/test_template_language, test_template_method, tests/samples/4_7_1_Special_elements/test_mustache_white_space, test_triple_brace
  - Notes: In every target language: `int` signed decimal, `bit` unsigned decimal at any width, `bool` `true` / `false`, `string` as is (4.7.1.1). The reference may have white space around it, a line break included: `{{ x }}`, but not inside it, and its indexes are identifiers or numbers. A mustache opens at the last `{{` before its `}}`, so `{{{x}}}` prints `{5}`, a brace around the value; this is the reading of PSSGen, as 4.7.1.1 has no escape for a brace and no rule for a run of braces; a `{{` is text when no `}}` follows it or another `{{` comes first, so in `# {{ note {{x}}` only `{{x}}` is expanded. Other mustache text is reported (see Lexical Conventions).

> [!WARNING]
> **`{{e}}` for an enum field**: 🟡 partial
> - LRM: 4.7.1.1, 20.5.3
> - Test: tests/samples/test_template_language, test_template_qualified
> - Notes: The LRM prints the name of the item (4.7.1.1), and a target language other than `ASM` does so. `ASM` prints the item's integer value, which the generated assembly uses; the language is matched exactly, so `asm` prints names. An enum item named directly, `{{A}}` or `{{e_t::A}}`, prints its name in the same way; an enum field whose value is no item prints the integer value.

- **`{{x}}` for a collection or struct field**: 🔴 unsupported
  - LRM: 4.7.1.1, 20.5.3
  - Message: `PSSInst.toTargetCode()`: `PSSListInst::toTargetCode is not implemented`
  - Notes: The class names the kind of the field. The expression of a mustache reference shall be of a scalar type (4.7.1.1), so the LRM defines no text form for these types.

- **`{{s[0]}}` on a string field**: 🔴 unsupported
  - LRM: 20.5.3
  - Message: `PSSInst.indexOf()`: `PSSStringInst::indexOf is not implemented`

- **Exec block tag, `exec header C = tag_s {.k = 1} : """...""";`**: 🔴 unsupported
  - LRM: 20.5.4
  - Message: `[UNSUPPORTED] exec block tag (PSS 3.1 Section 20.5.4) is not yet supported: '...'`
  - Test: tests/errors/lrm31-exec-block-tag, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of the tag and quotes the tag with its struct literal, e.g. `'cache_op_tag{.kind=kind}'`. A tagged block that is reported as a whole, e.g. a tagged `exec run_start` or `exec file`, gets the message of that block. A tagged block of a kind that its type does not allow, e.g. `exec body` in a struct, gets this message, not the message of the type.

- **Target-template function `target ASM function void f(...) = """...""";`**: 🔴 unsupported
  - LRM: 20.6
  - Message: `[UNSUPPORTED] target-template function (PSS 3.1 Section 20.6) is not yet supported: '...'`
  - Test: tests/errors/lrm31-target-template-function, src/test/java/pssgen/frontend/PSSUnsupportedScanTest.java
  - Notes: The message starts with the file, line and column of `target`. A `static` one prints `static function` (see Exec Blocks, Functions And Procedural Statements).

Fatal messages of the form `<Class>::<method> is not implemented` or
`<Class>.<method>() is not implemented`, and the `Syntax is not yet supported`
messages of `PSSGenVisitor.visitCasting_type()` and
`PSSGenVisitor.visitOpen_range_value()`, which no parse reaches, are internal:
no PSS construct is known to reach them. Reaching one is a PSSGen bug; please
report it with the input that caused it.

## Inputs With Several Unsupported Constructs

Before it builds the model, PSSGen looks for the following constructs in all
input files. Each is rejected wherever it appears, so their presence alone
decides that the input cannot be generated:

| Construct | Message of a single occurrence |
|---|---|
| `extend` | `PSSGenVisitor.visitExtend_stmt()` |
| `override` block | `PSSGenVisitor.visitOverride_declaration()` |
| `pool` declaration | `PSSGenVisitor.visitComponent_pool_declaration()` |
| `covergroup` declaration | `PSSGenVisitor.visitCovergroup_declaration()` |
| `typedef` | `PSSGenVisitor.visitTypedef_declaration()` |
| Base type `: base` of a component | `PSSGenVisitor.visitComponent_super_spec()` |
| Base type `: base` of an action | `PSSGenVisitor.visitAction_super_spec()` |
| Base type `: base` of a struct, flow object or resource | `PSSGenVisitor.visitStruct_super_spec()` |
| `abstract action` | `PSSGenVisitor.visitAbstract_action_declaration()` |
| `symbol` declaration | `PSSGenVisitor.visitSymbol_declaration()` |
| `forall` | `PSSGenVisitor.visitForall_constraint_item()` |
| Implication `a -> b` | `PSSGenVisitor.visitImplication_constraint_item()` |
| `parallel` | `PSSGenVisitor.visitActivity_parallel_stmt()` |
| Handle, data field, `constraint` or scheduling constraint in an activity | `PSSGenVisitor.visitActivity_stmt()` |
| Symbol call | `PSSGenVisitor.visitSymbol_call()` |
| `replicate` | `PSSGenVisitor.visitActivity_replicate_stmt()` |
| `super;` in an activity | `PSSGenVisitor.visitActivity_super_stmt()` |
| Floating-point constant | `[UNSUPPORTED] floating-point constant (PSS 3.1 Section 4.6.2)` |
| Mustache in a triple-quoted string expression | `[UNSUPPORTED] special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1)` |
| Mustache whose text is not a reference path that PSSGen expands, in a target template | `[UNSUPPORTED] mustache expression (PSS 3.1 Section 4.7.1.1)` |
| Control-flow directive in a triple-quoted string | `[UNSUPPORTED] control-flow directive (PSS 3.1 Section 4.7.1.2)` |
| Embedded comment in a triple-quoted string | `[UNSUPPORTED] embedded comment (PSS 3.1 Section 4.7.1.3)` |
| Width that is not a plain decimal number | `[UNSUPPORTED] width that is not a plain decimal number (PSS 3.1 Section 7.2.1)` |
| Enum base type | `[UNSUPPORTED] enum base type (PSS 3.1 Section 7.5.1)` |
| Multidimensional array | `[UNSUPPORTED] multidimensional array (PSS 3.1 Section 7.9.2)` |
| Cast to a reference type | `[UNSUPPORTED] cast to a reference type (PSS 3.1 Section 7.12.1)` |
| More than one index on a path element | `[UNSUPPORTED] more than one index on a path element (PSS 3.1 Section 8.6.2)` |
| Multidimensional component instance array | `[UNSUPPORTED] multidimensional component instance array (PSS 3.1 Section 9.1.4)` |
| `instance` component reference field | `[UNSUPPORTED] instance-qualified component reference field (PSS 3.1 Section 9.1.5.3)` |
| `override action` | `[UNSUPPORTED] override action declaration (PSS 3.1 Section 9.2.2)` |
| Stream flow object reference | `[UNSUPPORTED] stream flow object reference (PSS 3.1 Section 9.3.2)` |
| State flow object reference | `[UNSUPPORTED] state flow object reference (PSS 3.1 Section 9.3.3)` |
| Array of flow object references | `[UNSUPPORTED] flow object reference array (PSS 3.1 Section 9.3.4)` |
| `lock` or `share` resource claim | `[UNSUPPORTED] resource claim (PSS 3.1 Section 9.4.2)` |
| Template type declaration | `[UNSUPPORTED] template type declaration (PSS 3.1 Section 10.2)` |
| `monitor` as a type category, also of a `ref` parameter | `[UNSUPPORTED] type category monitor (PSS 3.1 Section 10.3.2)` |
| `numeric` as the type category of a template type parameter | `[UNSUPPORTED] type category numeric (PSS 3.1 Section 10.3.2)` |
| Template type instantiation | `[UNSUPPORTED] template type instantiation (PSS 3.1 Section 10.4)` |
| Action attribute initialization | `[UNSUPPORTED] action attribute initialization (PSS 3.1 Section 11.3.1.2)` |
| `atomic` block | `[UNSUPPORTED] atomic block (PSS 3.1 Section 11.3.7)` |
| `bind` that moves a reference of an action already solved to another object | `[UNSUPPORTED] bind that moves '...', a reference of an action already solved, to another flow object (PSS 3.1 Section 11.9)` |
| Hierarchical flow object binding | `[UNSUPPORTED] hierarchical flow object binding (PSS 3.1 Section 11.10)` |
| Range in a bind path | `[UNSUPPORTED] range in a bind path (PSS 3.1 Section 12.3.1)` |
| More than one index on a bind path element | `[UNSUPPORTED] more than one index on a bind path element (PSS 3.1 Section 12.3.1)` |
| `dynamic constraint` | `[UNSUPPORTED] dynamic constraint (PSS 3.1 Section 13.1.1)` |
| Generic constraint | `[UNSUPPORTED] generic constraint (PSS 3.1 Section 13.1.2)` |
| Soft constraint | `[UNSUPPORTED] soft constraint (PSS 3.1 Section 13.1.12)` |
| `dist` directive | `[UNSUPPORTED] dist directive (PSS 3.1 Section 13.1.13)` |
| Flow object whose values, when the scenario is complete, make a constraint of an earlier input false or fail its evaluation | `[UNSUPPORTED] a solve of a flow object under the constraints of every action that inputs it (PSS 3.1 Section 13.4.3) is not yet supported: after the solve of '...' the flow object of '...' has values on which this constraint of '...' is false: '...'`, or `... has values on which this constraint of '...' cannot be evaluated (...): '...'` |
| `monitor` declaration | `[UNSUPPORTED] monitor declaration (PSS 3.1 Section 16.1)` |
| `abstract monitor` declaration | `[UNSUPPORTED] abstract monitor declaration (PSS 3.1 Section 16.1)` |
| `cover` statement | `[UNSUPPORTED] cover statement (PSS 3.1 Section 16.1)` |
| `compile if` | `[UNSUPPORTED] compile if in a package (PSS 3.1 Section 19.2)`, and the other scopes |
| `exec pre_body` | `[UNSUPPORTED] exec pre_body (PSS 3.1 Section 20.1.2)` |
| `exec run_start`, `exec run_end` | `[UNSUPPORTED] exec run_start (PSS 3.1 Section 20.1.2)`, `exec run_end` |
| `exec` block in a struct or flow/resource object type | `[UNSUPPORTED] exec <kind> in a struct or flow/resource object type (PSS 3.1 Section 20.1.2)` |
| Target exec block in a component | `[UNSUPPORTED] target exec block in a component (PSS 3.1 Section 20.1.2)` |
| `super;` in an exec block | `[UNSUPPORTED] super statement (PSS 3.1 Section 20.1.4.2)` |
| `static` function | `[UNSUPPORTED] static function (PSS 3.1 Section 20.2)` |
| `target` or `solve` on a function declaration | `[UNSUPPORTED] platform qualifier on a function declaration (PSS 3.1 Section 20.2.1.3)` |
| `const` parameter | `[UNSUPPORTED] const parameter (PSS 3.1 Section 20.2.3)` |
| `numeric` parameter | `[UNSUPPORTED] type category numeric (PSS 3.1 Section 20.2.5)` |
| Exported function | `[UNSUPPORTED] exported function (PSS 3.1 Section 20.4.2)` |
| `exec file` | `[UNSUPPORTED] exec file (PSS 3.1 Section 20.5.2)` |
| Exec block tag | `[UNSUPPORTED] exec block tag (PSS 3.1 Section 20.5.4)` |
| Target-template function | `[UNSUPPORTED] target-template function (PSS 3.1 Section 20.6)` |
| `randomize` statement | `[UNSUPPORTED] randomize statement (PSS 3.1 Section 20.7.12)` |
| `yield` statement | `[UNSUPPORTED] yield statement (PSS 3.1 Section 20.7.13)` |

The rows with a `PSSGenVisitor` method carry the text `Syntax is not yet
supported: '...'`; an input with one of them stops with a PSS-ERROR that is
its line of the list shown further down, e.g.
`[UNSUPPORTED] test.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefbit[8]byte_t;'`.
The other rows are PSS 3.1 constructs that PSSGen parses but does not
implement; a single one of them also stops the run, with a PSS-ERROR of this
form:

```
[0.123s] PSS-ERROR: [UNSUPPORTED] test.pss:5:12: yield statement (PSS 3.1 Section 20.7.13) is not yet supported: 'yield;'
```

An input with two or more stops once, with one PSS-ERROR that lists every
occurrence in file order, without the occurrences nested inside another one:

```
[0.123s] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:
test.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefbit[8]byte_t;'
test.pss:6:12: PSSGenVisitor.visitActivity_parallel_stmt(): Syntax is not yet supported: 'parallel{dosub_a;dosub_a;}'
```

Each line gives file, line and column (counted from 0) of the construct. The
exit status is 1. tests/errors/unsupported-several,
tests/errors/unsupported-several-files and tests/errors/lrm30-several show the
message.
