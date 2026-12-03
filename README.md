# PSSGen

PSSGen is a test generator for the Accellera Portable Test and Stimulus Standard (PSS).
It reads PSS source files, builds the action and component model, solves the random
constraints of the root action and its activity, and expands the `exec` templates of
the selected actions into one output file, typically an assembly test (`test.s`).

PSSGen is written in Java; the PSS parser is generated with ANTLR 4 from the grammar in
`src/main/antlr`. It is distributed as a jar and, on x86-64 Linux, as a native
executable built with GraalVM.

- [Quick start](#quick-start)
- [Requirements](#requirements)
- [Building](#building)
- [Usage](#usage)
- [Testing](#testing)
- [Continuous integration](#continuous-integration)
- [Project layout](#project-layout)
- [Releasing](#releasing)
- [Known limitations](#known-limitations)
- [License](#license)

## Quick start

```
$ git clone https://github.com/andestech/pss-gen.git
$ cd pss-gen
$ make -C src                    # builds src/pssgen_<name>.jar
$ make -C tests                  # runs the regression tests
```

Generate a test from a PSS file:

```
$ java -classpath src/pssgen_$(bash make/build-name.sh).jar:antlr4/antlr-4.9.3-complete.jar \
       PSSGenMain tests/samples/test_hello_world/test.pss -o test.s -root pss_top::root_a
```

## Requirements

| Purpose | Requirement |
|---|---|
| Build | JDK 17 to 27 (the range Gradle 9.8.0 supports), GNU Make 3.82 or later, bash |
| Run the jar | Java 13 or later (the classes target Java 13) |
| Native executable (optional) | GraalVM Community Edition 17.0.9 with `native-image` |
| Random report (optional) | Python 3.6 or later |
| First build | Network access to services.gradle.org (Gradle 9.8.0) and Maven Central (ANTLR 4.9.3) |

Gradle is not installed separately: the wrapper `./gradlew` downloads the pinned version,
verifies its checksum and keeps it in the Gradle user home (`~/.gradle` unless
`GRADLE_USER_HOME` is set), together with the ANTLR jar. Every downloaded dependency is
checked against the sha256 in `gradle/verification-metadata.xml`; after changing a
dependency, regenerate the file with `./gradlew --write-verification-metadata sha256 jar test`
and compare the new checksums with the ones the repository publishes.

## Building

### Jar

```
$ make -C src
```

`make` runs `./gradlew jar installAntlrJar` (see `build.gradle`). It generates the parser
(package `pssgen.parser`) from `src/main/antlr/PSS.g4`, compiles `src/main/java` into
`build/`, and installs

- `src/pssgen_<name>.jar`: PSSGen, without its dependencies;
- `antlr4/antlr-4.9.3-complete.jar`: the ANTLR runtime that the jar needs on the classpath.

`<name>` is the content of the file `VERSION` on a release commit, else the output of
`git describe` (`bash make/build-name.sh` prints it), so every commit installs a jar of its
own name. `make -C src clean` removes `build/` and every `src/pssgen_v*` jar and executable.

### Native executable

```
$ make -C src bin
```

builds the jar and then `src/pssgen_<name>` with GraalVM `native-image`. When GraalVM is
not found, `make bin` prints `Skipping native-image` and builds the jar only.

### Selecting the JDK

`src/Makefile` and `tests/Makefile` choose the JDK in `make/jdk.mk`:

1. `PSS_JDK=<jdk directory>` on the command line or in the environment, if given;
2. otherwise GraalVM, when it is installed at `tools/graalvm-community-openjdk-17.0.9+9.1`
   (or at `GRAALVM_PATH=<its bin directory>`): the jar, the regression runs and the
   native executable then all use the same JDK;
3. otherwise `java` on the `PATH` (Gradle uses `JAVA_HOME` first).

`make PSS_JDK=` forces case 3 even when GraalVM is installed.

To install GraalVM, download GraalVM Community Edition 17.0.9 from
https://github.com/graalvm/graalvm-ce-builds/releases/tag/jdk-17.0.9 and unpack it into
`tools/`. The directory is ignored by git.

### Proxy and offline builds

Java ignores the `http_proxy` and `https_proxy` variables. `make -C src` passes a proxy
given as `http://host:port` in these variables to Gradle. Proxy credentials and
`no_proxy` are not passed on; set them in `$GRADLE_USER_HOME/gradle.properties`
(`systemProp.https.proxyUser`, `systemProp.http.nonProxyHosts`, ...).

On a host without network access, either reuse a Gradle user home that has already run
a build, or build on another host and copy `src/pssgen_<name>.jar` and
`antlr4/antlr-4.9.3-complete.jar`.

### PSS_HOME

The Makefiles find the checkout they belong to, so `PSS_HOME` does not need to be set.
If it is set, it must point at a checkout that contains `VERSION`.

## Usage

```
java -classpath pssgen_<name>.jar:antlr-4.9.3-complete.jar PSSGenMain [options] file...
pssgen_<name> [options] file...
```

| Option | Meaning |
|---|---|
| `-o <file>` | Output file. Required. |
| `-f <file>` | Read options and input files from a file list (see below). |
| `-y <directory>` | Add every `*.pss` file in the directory as an input file. |
| `-root <action>` | Root action, as a qualified name. Default: `pss_top::root_a`. |
| `-seed <integer>` | Seed of the random generator (64-bit). Default: `1234`. |
| `-set_random_limit <integer>` | Maximum number of attempts per randomization. Default: `2000`. |
| `-solver <name>` | Constraint solver: `uniform` (default; falls back to `retry`; see below), `retry` (falls back to `propagate`) or `propagate`. |
| `-info` | Print `PSS-INFO` messages. |
| `-debug` | Print `PSS-DEBUG` messages. |
| `-debug_random` | Print the randomization sequence; implies `-debug`. |
| `-warn_int_overflow` | Warn where an integer value is not kept (see [Integer overflow warnings](#integer-overflow-warnings)). |
| `-help` | Print the usage text and exit. |

Every other argument is an input file. For a given set of input files, options and seed,
the output file is the same on every run of one PSSGen version. A later version keeps that
output unless its release note lists a change of it under Notable changes; the output it
gives instead is equally valid for the input.

### Constraint solvers

`-solver retry` draws every random field of an action, narrows the domains of fields
compared with a value, and draws again until all constraints hold or `-set_random_limit`
draws have failed. It was the default solver of the versions before 3.1.0, so its random
sequence, together with the order in which an activity and the actions it traverses take
their random values, gives the output those versions give for a given seed, apart from
the changes their release notes list. When it fails (the draws run out, or a narrowed
domain becomes empty) it solves the action again with `-solver propagate`, starting from
the domains the fields had before. A domain narrowed by the value drawn for another field
(`a < b` narrows `a` by the `b` of this draw) is empty for that draw, not for the model;
so when the first attempt ended at an empty domain and the draws of the second run out, a
third attempt draws as the first does, with a draw that empties a domain counted as a
failed draw. Only when every attempt fails is the failure of the first one reported.
`-info` prints a line for each further attempt.

A solve whose draws run out ends in
`[RANDOMIZE] <file>:<line>:<col>: randomize fail in the solve of '<action>': the values of the last draw do not satisfy '<constraint>'`.
The location is that of the constraint named, one that the last draw of the reported
attempt does not satisfy. It is where to look first, not a proof that this constraint
cannot hold: the draws can also run out on a model that has a solution (see Solving a
constraint that draws cannot find).

`-solver propagate` first narrows the domains of the int, bit and bool fields of linear
comparisons (`==`, `!=`, `<`, `<=`, `>`, `>=` over sums of fields times constants, and
`in` with constant values) until no domain changes, and reports an over-constrained field
before any draw. A `||` of such comparisons leaves each field the values that one of its
operands leaves it, so `v in [1..3] || v in [7]` on a `rand int v` is drawn from 1, 2, 3
and 7, and in `a == 1 || b == 2` the field drawn second takes the value that the first
leaves it. The int and bit operands of a `unique` are narrowed as well: a value that one
operand has is a value of no other, so 16 elements of `bit[4]` under `unique` take each
of the 16 values once. It then draws these fields one by one from what the earlier values
leave, the operands of a `unique` each from the values left with the same probability,
and when a constraint does not hold it draws only the fields of the violated constraints
again. Fields it does not narrow (strings, enums, fields in `if` or `foreach`
constraints) get their domains as with `-solver retry`; a draw that leaves one of them
an empty domain is a failed draw, and when the draws run out the field of the last such
draw is reported as over-constrained. It solves constraints such as
`a == b` or `a + b == 1000` on wide fields, on which the first attempt of `-solver retry`
can use up `-set_random_limit`; for a given seed it produces other values than
`-solver retry`. Both solvers draw an int, bit or bool field from the values its domain
holds at that draw, each with the same probability however the values are split
(`in [1..3, 10, 20..35]`, `!= 2`), unless a constraint on a bit-select or a part-select
of the field narrows it.
Neither solver guarantees that every solution of several fields is drawn with the same
probability; `make -C tests random` shows what each of them draws (see Random distribution
and run time).

`-solver uniform`, the default, draws every solution of a solve with the same
probability: of the int, bit and bool fields that the constraints of the action read, each
assignment that satisfies them is as likely as any other, given the values that earlier
solves drew (each traversal of an action is a solve of its own, so `a < b` on a field of
another action is solved for the value that action already has). It narrows the domains as
`-solver propagate` does and then draws each such field from its narrowed domain by value,
except a field that an equality gives with coefficient 1 or -1 (`a == b`,
`a + b == 1000`), which is computed from the others; a draw that does not satisfy every
constraint is drawn again as a whole, up to 500 draws or `-set_random_limit`, whichever
is lower. A solve it cannot draw so is solved by `-solver retry` from the same point of the
random sequence, so it gets the output that `-solver retry` gives (after the `-debug`
lines of the draws it rejected), and `-info` prints
`uniform solver: <reason>; solving with -solver retry`. That is a solve with a default
constraint, a rand list, an `if` or `foreach` constraint, a call or a conditional operator
in a constraint, an index that reads a random field, a random string or enum field that a
constraint reads, a bit-select, a part-select or an operand of `%`, a shift or a bitwise
operator that reads a random field, a constraint that reads no random field and does not
hold, or a solve whose 500 draws find no solution.

### File list

A file list holds one entry per line. Empty lines and lines that start with `#` are
skipped, and `$NAME` is replaced by the value of the environment variable `NAME`. A line
with one word is an input file; a line with two words sets an option: `-o <file>`,
`-y <directory>` or `-root <action>`.

```
# pss.f
$PROJECT/pss/common.pss
test.pss
-o test.s
-root pss_top::root_a
```

### Messages and exit status

Messages are printed on standard output with the time since start:

```
[0.152s] PSS-INFO: parse file 'test.pss'
[0.731s] PSS-WARNING: ...
[0.006s] PSS-ERROR: [OPT] invalid value 'abc' for option '-seed': expected an integer
```

Some failures inside PSSGen, such as a method that is not implemented for a
construct, are reported without an ID as `<Class>.<method>(), Ln<line>: <message>`.

| Exit status | Meaning |
|---|---|
| 0 | The output file was written, or `-help` printed the usage text. |
| 1 | An error was reported, or PSSGen was started without arguments. |

After an error, the output file may be missing or incomplete.

### Integer overflow warnings

A value that does not fit its integer type is truncated without a message (PSS 3.1
Section 8.7). With `-warn_int_overflow`, PSSGen prints a `PSS-WARNING: [INT-OVERFLOW]` line
for each of these, located at the statement, the declaration or the function call where it
happens:

- a store into an `int`, `int[N]` or `bit[N]` field, local, parameter, return value or
  static constant, or into a part-select `x[msb:lsb]` of one, that keeps a different value
  than the one given: an assignment, a compound assignment, an initializer, an argument or a
  returned value. A store is not reported when it keeps the value the expression has on
  integers of unlimited size, each signed operand at its own value: with `int x = -1`,
  `-((-1*x) & 0x7FF)` is 2^65-1 at `bit[65]` but -1 on unlimited integers, so an `int`
  that keeps -1 is not reported, while `u * 2` with `bit[64] u = 0xFFFFFFFFFFFFFFFF` is
  2^65-2 on both, so an `int` that keeps -2 is;
- an addition, subtraction, multiplication, left shift or negation evaluated at 32 bits, the
  width of `int`, whose result wraps. Where the 32 bits come from the target of an assignment,
  initializer, argument or returned value that is wider than the expression, the warning
  says so: with `bit[3] b = 5` and `int n = 60`, `t = b << n` into an `int t` reports
  `'b<<n' at bit[32] (the width of its int[32] target) wraps ...`. In `x op= e` the width
  of `x` comes from `x` as an operand, which the warning does not mark;
- a negative `int` operand that the operator converts, by Section 8.7.1, to an unsigned type
  wider than 32 bits, such as `x + 0x10`, which zero-extends it from 32 bits, where a bit of
  it from bit 32 up reaches what is read of the result. Bits only reach higher bits through
  `+`, `-`, `*`, `&`, `|`, `^`, `~`, unary `-` and `<<`, and `&` with a literal clears
  those above the literal, so `x + 0x10` stored into a target of up to 32 bits, or
  `x & 0x7FFFFFFF` anywhere, reads none of them; every bit of an operand of a comparison,
  `/`, `%` or `>>` is read.

```
[0.342s] PSS-WARNING: [INT-OVERFLOW] t.pss:9:12: the store into 'pss_top.root_a.a' (int[32]) keeps 0 of the value 4294967296
[0.346s] PSS-WARNING: [INT-OVERFLOW] t.pss:11:12: 'g*g' at int[32] wraps the value 4294967296 to 0
```

The column counts from 0. Each site prints one line per target or operator, with the values
of its first occurrence. Constraints are not checked, since they are solved on integers of
unlimited size (see [Known limitations](#constraints-are-solved-on-integers-of-unlimited-size)),
nor are the expressions in `{{ }}` of a target-template exec block. The option changes no
output file. A local variable is named by its own name at its declaration and by its path
after it. Where a field declared `int` holds a different value than the same field declared
`int[65]`, one of these warnings names it, so a warning names a field that needs a wider
type when the value is meant to be kept.

### Using PSSGen as a library

`pssgen.cli.PSSGenMain.run(String[] args, PrintStream out, PrintStream err)` runs one
generation with command-line arguments in the calling JVM and returns the exit status the
command line would have; messages and error reports go to `out`, the stack trace of a
wrapped exception to `err`. It never ends the JVM, and generations run this way one after
the other give the same output as separate command lines: everything a run owns (options,
messages, random source, output file) is in a `pssgen.util.PSSRun` object, not in static
fields.

The stages `parseFiles`, `createModel`, `traverseRootAction` and `realizeTest` take the
`PSSRun` as their first argument; `new PSSGenOpt(args, run)` reads the options into it. A
failure inside them throws `pssgen.util.PSSException` (a `RuntimeException`): `getID()` is
the error ID, `getMessage()` the message, `getStatus()` the exit status and `getReport()`
the text the command line would print, once `setStartTime(run.log().startTime())` has given
a PSS-ERROR the start time its elapsed-time prefix counts from.

## Testing

### Unit tests

```
$ make -C src unit-test
```

runs the JUnit 5 tests in `src/test/java` with `./gradlew test`; the report is
`build/reports/tests/test/index.html`. They pin the behaviour of single classes (values,
domains, the random source) and run whole generations in one JVM.

`PackageLayeringTest` reads the compiled classes with `jdeps` and fails when a package
depends on one the layering does not allow: `cli` and `frontend` sit on top, the core
packages (`model`, `inst`, `value`, `expr`, `solver`, `activity`, `proc`) depend only on
each other and on `util`, and neither the core nor `util` uses the parser. The test's
class comment lists the allowed edges and explains them.

`ModelDumpTest` compares the model that the frontend builds for a set of inputs with the
text in `src/test/resources/pssgen/frontend/model_dump/`. After a change that is meant to
alter the model, `PSSGEN_UPDATE_DUMPS=1 make -C src unit-test` rewrites those files, and
the diff shows what changed.

### Regression tests

The regression tests live in `tests/`, in four suites: `samples/` (language features),
`issues/` (reproductions of reported issues), `cli/` (command-line options, error
messages and exit status) and `errors/` (the messages reported for invalid PSS input). A
test is a directory that holds `test.pss` and, for a test that must produce output, the
expected output `test.s.golden`.

```
$ make -C src                                   # build the jar first
$ make -C tests                                 # every suite
$ make -C tests SUITES=issues                   # one suite
$ make -C tests TESTS=samples/test_hello_world  # one test
$ make -C tests bin                             # with the native executable (make -C src bin)
$ make -C tests clean                           # remove the test outputs
```

`tests/run-tests.sh` runs PSSGen in the test directory as
`-info test.pss -o test.s -root pss_top::root_a` and writes its output to `run.log`. The
test passes when

- the exit status is 0 for a test with `test.s.golden`, or 1 for a test without one;
- `test.s` equals `test.s.golden` (the differences go to `diff.log`), or no `test.s` is
  written when there is no golden file.

A test can change this in an optional `test.cfg`:

```
# PSSGen arguments, split at white space
args   = -info test.pss -o test.s lib.pss -root pss_top::root_a -seed 7
# expected exit status
status = 1
# text that run.log must contain; may be repeated
expect = PSS-ERROR: [OPT] option '-o' needs a value
# do not run the test, with the reason
skip   = PSSGen exits with an error
```

Each suite prints one line per test, writes them to `<suite>/summary.log` and ends with
the totals:

```
./test_hello_world: PASS
...
samples: TOTAL=<n>, PASS=<n>, FAIL=<n>, SKIP=<n>
```

`make -C tests` fails when a test fails. `.github/scripts/check-summary.sh tests/samples
tests/issues tests/cli tests/errors` prints the counts and one line per test that did not
pass.

To add a test, create a directory in a suite with `test.pss`, check the output of
`make -C tests TESTS=<suite>/<test>`, and save the reviewed `test.s` as `test.s.golden`.

To see which results differ between two versions, run the tests with both:

```
$ make -C tests compare BASE=vX.Y.Z                 # BASE: a release tag or the path of a jar
$ make -C tests compare BASE=/abs/old.jar NEW=/abs/new.jar   # NEW defaults to the jar of this checkout
```

Jar paths must be absolute, because `make -C tests` resolves relative paths from `tests/`.
A tag as `BASE` downloads that release's jar. `SUITES` and `TESTS` select tests as above. The
output is in `build/compare/<base>_vs_<new>/`; `report.md` there counts the tests per class
(`STATUS`, `OUTPUT`, `MESSAGE`, `SAME`, `SKIP`) and shows the first lines of each difference.
The exit status is 0 whenever the comparison ran. `docs/RELEASE.md` describes the classes.

### Random distribution and run time

The cases in `tests/random/` show which values PSSGen draws, how often, and how long a run
takes. They have no expected result and are not part of `make -C tests`: each case draws one
kind of random value some thousand times in one run, and a report counts the values per
solver.

```
$ make -C src                                       # build the jar first
$ make -C tests random                              # every case, solvers uniform, retry and propagate, seed 1234
$ make -C tests random CASES="domain select"        # the named cases only
$ make -C tests random SOLVERS=retry SEEDS="1 2 3"  # one solver; the samples of the seeds are added up
$ make -C tests random TIMEOUT=60                   # seconds allowed per run; default 300
$ make -C tests random-bin                          # with the native executable (make -C src bin)
```

It needs Python 3.6 or later (`PYTHON=<command>` selects it). Every run prints a line with
its wall time, the number of output lines that hold a sample, and `ok`, `exit <n>` or
`timeout`; a run that fails does not stop the others. The report is
`build/random/<build name>/report.md` (`<build name>_bin` for `random-bin`), and the output
and the messages of each run are next to it, in `<case>/<solver>/seed_<n>.s` and
`seed_<n>.log`.

| Case | What is drawn |
|---|---|
| `baseline` | Nothing: an action with no random field, as the reference for the run time |
| `scalar` | `bit`, `int`, `bool` and enum fields without a constraint |
| `domain` | A field compared with constants: `in` with ranges and single values, relational bounds, `!=`, strings, enum items |
| `relation` | Fields compared with each other: `lo < hi`, a chain `a < b; b < c;`, `==`, `!=` |
| `sum` | `x + y == 100` and `s + t <= 10` |
| `conditional` | `if` / `else` constraints, where one field selects the constraint on another |
| `unique` | `unique` on fields and on an array |
| `array` | Elements of rand arrays under `foreach` constraints |
| `bit_select` | Constraints on a bit-select or a part-select |
| `inline_with` | In-line `with` constraints of a traversal |
| `flow` | A rand field of a buffer, constrained by the buffer, its producer and its consumer |
| `select` | The branch of a `select`: without weights, with weights, with a guard |
| `schedule` | The order in which a `schedule` traverses three actions |
| `wide_relation` | `a == b`, `x + y == 1000` and `lo < hi` on `bit[32]` fields, which a draw of both fields rarely satisfies |

`report.md` has two parts. **Run time** has one row per case and solver: the number of
runs (one per seed), the sample lines of a run, the wall and CPU time of a run as the mean
of the runs, and the wall time per line. The times include the start of PSSGen, the parsing
of the case and the traversals; `baseline` has these costs without any draw. **Distribution**
has one table per value that a case prints, with the solvers side by side:

```
#### pieces

rand bit[8], in [1..3, 10, 20..35], 20 values in pieces of 3, 1 and 16

- retry: <n> samples, <n> different values, min <n>, max <n>, mean <x>, chi-square <x> on <n> degrees of freedom
- propagate: <n> samples, ...

value    even  | retry: count, share                   | propagate: count, share
1        5.0%  |    <n>  <x>% #######               |    <n>  <x>% ######
2        5.0%  |    <n>  <x>% #######               |    <n>  <x>% #######
...
```

A table has a row per different value; an integer value with more than 32 different values
is grouped into 10 ranges between the smallest and the largest value drawn. `count` and `share`
are the samples of the row, and the bar is the count relative to the largest count of the
column. `even` is the share the row has when the values drawn are all equally likely, and
chi-square compares the counts with it: for an even draw it is near the number of degrees of
freedom, and it grows with the number of samples for any other draw. `even` is a reference,
not the expected result: the weights of a `select` are not even on purpose, and for fields
that limit each other (`lo < hi`) equally likely solutions do not give each field an even
share.

To add a case, create `tests/random/<case>/draw.pss` with the root action `pss_top::root_a`,
which traverses, in a `repeat`, an action that prints what it drew. `tests/random-report.py`
reads the output line by line:

| Line | Meaning |
|---|---|
| `# <text>` | Describes the case |
| `# <name>: <text>` | Describes the value `<name>` |
| `<name>=<value>` | A sample of `<name>`; a line may hold several, split at white space |
| `<name>+=<value>` | Appends `<value>` to the open sample of `<name>`, a sequence such as the order of a `schedule` |
| `<name>=` | Ends the open sample of `<name>` |

Every other line is skipped. The existing cases print the `#` lines once, from an action
`legend_a` in front of the `repeat`.

## Continuous integration

`.github/workflows/ci.yml` runs on every push, on pull requests and on demand. Its job
runs on `ubuntu-24.04` with Temurin JDK 17: it checks that `gradle/wrapper/gradle-wrapper.jar`
is the wrapper of an official Gradle release, downloads Gradle with retries
(`.github/scripts/fetch-gradle.sh`), builds the jar, runs `make -C tests`,
annotates the tests that did not pass with `check-summary.sh`, runs the unit tests (also
after a failed regression), and uploads the `summary.log` files, the per-test `run.log`,
`result.log` and `diff.log` and the unit test reports as the artifact `regression-logs`,
also after a failure. It also runs the tests of the release scripts
(`python3 -m unittest discover -s .github/scripts/release -p 'test_*.py'`) and the self-test of
the comparison flow (`bash tests/compare-test/run.sh`). On a pull request into `develop` or
`hot_fix`, the job "Contribution rules" (`.github/scripts/check-contribution.sh`) fails when the
pull request changes `VERSION` or adds a `.jar` or `.class` file.

`.github/workflows/release-check.yml` runs on pull requests into `main`: it checks the version,
the issue range and the release note of a release pull request, runs the build and the tests,
and compares the outputs with the previous release. `.github/workflows/release.yml` runs on
every push to `main`: it tags the release merge commit, publishes the GitHub Release and syncs
`develop` and `hot_fix` to the tag. Both are described in `docs/RELEASE.md`.

The actions the workflows use are pinned to full commit SHAs, with the release in a comment. To
update one, take the commit of the new release tag from the action's own repository, for
example `git ls-remote https://github.com/actions/checkout 'refs/tags/v7*'` (for an
annotated tag, the `^{}` line), and replace both the SHA and the comment.

## Project layout

| Path | Content |
|---|---|
| `src/main/java/pssgen/` | PSSGen sources, one directory per package (see below) |
| `src/main/java/PSSGenMain.java` | Launcher that keeps the command name `PSSGenMain` |
| `src/main/antlr/` | Grammar: `PSS.g4` and the `PSS_*.g4` files it imports |
| `src/test/java/` | Unit tests (JUnit 5), run by `make -C src unit-test` |
| `src/Makefile` | `make`, `make bin` and `make unit-test`; the jar and the native executable are installed next to it |
| `make/common.mk`, `make/jdk.mk` | Settings shared by `src/Makefile` and `tests/Makefile`: paths, version, JDK |
| `make/build-name.sh` | Prints the build name: `VERSION` on the release commit, else `git describe` |
| `tests/` | Regression tests (`samples/`, `issues/`, `cli/`, `errors/`) and their runner `run-tests.sh`; the cases of `random/` and their report `random-report.py` |
| `antlr4/` | License of ANTLR; `make -C src` installs the ANTLR jar here |
| `docs/SUPPORT.md` | Support matrix: LRM sections, their status, messages and tests |
| `docs/RELEASE.md` | Branches, versions and the release flow |
| `CONTRIBUTING.md` | How to report an issue and open a pull request |
| `docs/Doxyfile` | API documentation: `mkdir -p build && doxygen docs/Doxyfile` writes `build/doxygen/` |
| `build.gradle`, `settings.gradle`, `gradlew`, `gradle/` | Gradle build and wrapper |
| `.github/` | CI and release workflows, their check scripts, issue and pull request templates |
| `.github/scripts/release/` | `release.py` and its modules, the release flow, with their unit tests |
| `tools/` | Local toolchains such as GraalVM; not stored in git |
| `build/` | Build output; not stored in git |

PSSGen packages, in pipeline order:

| Package | Content |
|---|---|
| `pssgen.cli` | Entry point `PSSGenMain` and the command-line options `PSSGenOpt` |
| `pssgen.parser` | Lexer, parser and visitor interfaces generated from `PSS.g4` (in `build/` only) |
| `pssgen.frontend` | `PSSGenVisitor`, which turns parse trees into the model, and the syntax-error listener |
| `pssgen.model` | Type model: packages, components, actions, structs, data types, functions |
| `pssgen.activity` | Activities, traversals and action inference |
| `pssgen.inst` | Instances created when the root action is traversed, and the collection interfaces |
| `pssgen.expr` | Expressions |
| `pssgen.value` | Values that expressions evaluate to, and number literals |
| `pssgen.solver` | Constraints, domains and the solver |
| `pssgen.proc` | Procedural statements, exec blocks and target code |
| `pssgen.util` | Messages, `PSSException`, the random generator and the output file |

## Releasing

`VERSION` is the only file that names the version. Contributors open pull requests into
`develop` (features) or `hot_fix` (fixes, with an issue), never into `main`; a contribution
brings its tests and its line of the release note, and never changes `VERSION` or commits a
jar. A release is a pull request from `develop` (minor or major) or `hot_fix` (patch) into
`main`, opened as a draft by the repository owner, who then chooses the version with
`python3 .github/scripts/release/release.py prepare <major|minor|patch>`; the release-check
workflow checks it. Merging it tags the commit, publishes the GitHub Release with
`pssgen_vX.Y.Z.jar`, `antlr-4.9.3-complete.jar` and `SHA256SUMS`, and syncs `develop` and
`hot_fix` to the tag. A jar built from any other commit is named after `git describe`. See
[docs/RELEASE.md](docs/RELEASE.md), and [CONTRIBUTING.md](CONTRIBUTING.md) for issues and
pull requests.

## PSSGen extensions

PSSGen accepts a few constructs that the LRM does not define or forbids. They are supported:
the regression tests pin them, and a change to them is a change of PSSGen's behavior.
[docs/SUPPORT.md](docs/SUPPORT.md) marks each as partial.

### Absolute paths from `pss_top`

`pss_top.<field>` and `pss_top.<sub>.<field>` name a field of the root component and of a
component instantiated in it; `pss_top.root_a.<field>` and `pss_top.root_a.<handle>.<field>`
name a field of the root action and of a sub-action handle of it. They can be read in every
exec block and function, in constraints, activities, templates and field initializers, and
assigned in the exec blocks and functions where the field may be written (see below), from any
action, also one of a component that is never instantiated:

```pss
function int seen() { return pss_top.count; }

component lib_c {
    action step_a {
        int n = 0;
        exec post_solve {
            pss_top.count = pss_top.count + 1;   // persists for the actions solved later
            n = seen();
        }
        exec body ASM = """ # step {{n}}""";     // step 1, then step 2
    }
}

component pss_top {
    mutable int count = 0;
    action root_a {
        activity { do lib_c::step_a; do lib_c::step_a; }
    }
}
```

The LRM reads a root component field so in its own example (PSS 3.1 Section 7.9.3), and it lets
an action write one only when the field is declared `mutable`: "Component data fields are
considered immutable once construction of the component tree is complete. Actions can read the
value of these fields, but cannot modify their value. Fields declared as mutable are an
exception and may be modified after the construction of the component tree" (PSS 3.1 Section
9.1.4.1 e)). PSSGen checks both rules, whatever path the write takes: a write to a field without
`mutable` after the `init_down` and `init_up` blocks of the whole tree have run is an error, and
so is a write to a `mutable` field from a target exec block (PSS 3.1 Section 9.1.6). The fields
of the root action, written as `pss_top.root_a.<field>`, are action fields, which `mutable`
does not apply to. The LRM has no absolute path to an action instance at all. In PSSGen these
paths are the way to share mutable state between actions that do not traverse one another. A
description meant for other LRM tools keeps such state in flow or state objects instead; PSSGen
does not run pools. The paths work when the root component is named `pss_top`, and a field or
local named `pss_top` comes first.

### Actions of components that are not instantiated

An action may be traversed although the subtree its component context is chosen from has no
instance of its component type. Components then serve as namespaces of actions:

```pss
component util {
    action step_a { exec body ASM = """ # step"""; }
}

component pss_top {
    action root_a { activity { do util::step_a; } }
}
```

The LRM makes such a traversal illegal: "Only actions defined in the scope of instantiated
components can legally participate in a scenario" (PSS 3.1 Section 9.1.5). The component
context of a traversed action is chosen among the instances of its type in the subtree of the
context of the action that traverses it (PSS 3.1 Section 11.3.1.1 f)). When that subtree has
none, PSSGen runs the action on the first instance of the type that a walk of the component
fields from the root finds, in declaration order, a walk that does not enter component arrays;
when it finds none, on the first array element of the type in the tree, in declaration and
index order; and when the tree has no instance of the type, on the root component instance, as
`step_a` above does. No random value is drawn and no message is written. Its `comp` is that instance,
and an unqualified call of a component function in the action runs on it. A constraint on its
`comp` sees only that instance.

## PSS 3.1 deviations

PSSGen reads the constructs below in another way than PSS 3.1 does. It writes no message
where one of them is used, apart from the two cases the last two rows name, and no option
turns one on. [docs/SUPPORT.md](docs/SUPPORT.md) has an entry for each, with the tests that
pin it.

| Construct (PSS 3.1 section) | PSS 3.1 | PSSGen |
|---|---|---|
| A number without a size (4.6.1, 8.7.1) | 32 bits at least; a number that needs more has the bits it needs | 65 bits, or the bits the number needs; see [A number without a size is 65 bits](#a-number-without-a-size-is-65-bits) |
| Expression in a constraint (8.7) | has the bit size and signedness of its operands | solved on integers of unlimited size; see [Constraints are solved on integers of unlimited size](#constraints-are-solved-on-integers-of-unlimited-size) |
| `{{e}}` of an enum field in an `ASM` target template (4.7.1.1) | prints the name of the item | prints the integer value; every other language prints the name |
| `{{{x}}}` in a target template (4.7.1.1) | no rule for a run of braces | a mustache opens at the last `{{`: prints `{`, the value and `}` |
| Compound action with an `exec body` (9.2.1) | illegal | accepted; see [A compound action may have an `exec body`](#a-compound-action-may-have-an-exec-body) |
| Static constant of a component read as `comp.<name>` (9.1.4.1 f)) | illegal | accepted |
| `;` after an in-line `with { ... }` (11.3.1, B.9) | an empty statement, so `if (c) a with {...}; else ...` is illegal | part of the traversal |
| Access modifiers `public`, `protected`, `private` (17.4) | limit the access to an attribute | read and not enforced |
| `import` in a package declaration statement (18.1.3) | limited to that statement | applies to every statement of the package |
| `import` in the global scope of a file (18.1.3) | limited to that file | applies to every file of the run |
| Constant referenced in the initializer of another constant before its declaration (18.2 c)) | illegal | accepted |
| Aggregate constant or literal passed to a parameter without `const` (20.2.3) | illegal | accepted; a write to the constant in the function is an error |
| `float32` or `float64` field (7.3) | a supported type | not supported, and reported only when the type that holds the field is instantiated |

## Known limitations

[docs/SUPPORT.md](docs/SUPPORT.md) lists, per section of the LRM, which constructs PSSGen supports, which it
accepts with a deviation, and the message it stops with for the others.

### A number without a size is 65 bits

A number without a size, such as `0xFFFFFFFF` or `1`, has 65 bits, or the bits it needs,
where the LRM gives it at least 32 (PSS 3.1 Section 4.6.1; Section 8.7.1, Table 21), so that
a 64-bit unsigned value is positive. An expression with such an operand is evaluated at 65
bits and does not wrap at 32: `(0xFFFFFFFF + 1) == 0` and `-1 == 0xFFFFFFFF` are false in
PSSGen and true by the LRM, and with `int a = 0x7FFFFFFF`, `a + 1 > a` is true, where the
LRM wraps the sum. `int` itself has 32 bits, as the LRM says (Section 7.2, Table 6): a value
stored into an `int` keeps its low 32 bits, so `int s = 1 << 31;` holds -2147483648, and an
operator whose operands are all `int` is evaluated at 32 bits. Use `int[64]` or `bit[64]`
for a 64-bit value.

### Constraints are solved on integers of unlimited size

PSS 3.1 Section 8.7 gives every expression a bit size and a signedness, and PSSGen follows it
in exec blocks, functions, initializers and activity expressions. In a constraint it does
not: both solvers work on integers of unlimited size, so an operation does not wrap at the
size of its operands:

```pss
bit[4]      n4 = 15;
int[8]      s8 = -1;
rand bit[4] a;
rand bit[8] g;

constraint {
    if ((n4 + 4'h1) == 4'h0) a == 1; else a == 2;   // a is 2; by the LRM the sum is 0 at 4 bits, a is 1
}
constraint g == s8 + 8'h00;   // [OVERCONSTRAINT]: the sum is -1; by the LRM it is 255 at 8 bits
```

The operands of a comparison themselves are read by its type, as the LRM does: a sized signed
number, a cast to a signed type, and a field or a static constant of a signed type that is an
operand of the comparison, not of an operator in it. `constraint g == 8'sh80;` gives g 128,
`constraint g == (int[8]) 200;` 200 and `constraint g == s8;` 255. An operator on a sized
signed number or a cast wraps at the size of an unsigned comparison: `constraint g == -8'sh80;`
gives g 128 (docs/SUPPORT.md, Bit size and signedness of an expression).

The type of the field still limits the values it can take. Code that a constraint reads but
that is not part of it (a field initializer, a field an exec block has set, the body of a
function it calls) is evaluated by Section 8.7. Where the wrap matters, compute the value
there and constrain the field to it.

### A compound action may have an `exec body`

The LRM forbids a compound action, one with an `activity`, to specify a `body` exec block
(PSS 3.1 Section 9.2.1). PSSGen accepts it and does not report it: the body's output comes
before the output of the actions its activity traverses.

```pss
action region_a {
    exec body ASM = """region:""";   // printed first
    activity {
        do fill_a;                   // then the body of fill_a
    }
}
```

A description meant for other LRM tools should move the body into an atomic action that the
activity traverses first.

### An activity expression behind a traversal that waits for a flow object

PSS 3.1 Sections 11.3.1 and 13.4.8 evaluate an activity expression at its point in the flow,
after the traversals in front of it. PSSGen solves those traversals when it reaches a
`foreach`, `repeat`, `if`, `match` or `select` whose expression is not a literal, but only up
to the first one with a flow object input or output that is still unbound, which a `bind`
statement further on binds, or which, once the whole activity is evaluated, reads an
earlier output or gets an inferred action. An input that `bind` statements or equality
constraints bind to other inputs only waits the same way: its object gets its producer once
the activity is evaluated. So does an input that equality constraints only bind to the
output of an action traversed after it, which is not produced yet. An expression behind
that traversal reads values as they were before it, since neither it nor any traversal
after it is solved yet:

```pss
activity {
    do cons_a;               // input decided after the activity
    p;
    c;
    bind p.o c.i;
    repeat (c.i.v) { ... }   // c.i.v is not solved yet: no iteration
}
```

A read of a handle field there stops with `[PSSMemberPathElemExpression] ... is not defined.`
Put the traversals that the expression reads, with the `bind` statements of their flow
objects, before the traversal that waits for a flow object, and bind an input that waits for
a producer to the output of a traversal in front of it.

### `repeat (index : count)` and `this`

Inside `repeat`, `this` does not refer to the index variable. A constraint such as
`foo_val == this.foo_val` refers to `foo_val` of the enclosing action instead, and the
traversal fails:

```pss
action main {
    activity {
        repeat (foo_val : 5) {
            do foo with { foo_val == this.foo_val; };
        }
    }
}
```

Give the index a name that the called action does not use:

```pss
action main {
    activity {
        repeat (i : 5) {
            do foo with { foo_val == i; };
        }
    }
}
```

### Solving a constraint that draws cannot find

Every solver finds a solution by drawing values and checking the constraints, so a model
whose solutions are a tiny part of the value space can use up `-set_random_limit` draws:

- A chain of comparisons that share a field (`a < b; b < c;`) inside an `if` or `foreach`
  constraint on wide fields, e.g. `bit[31]` fields with `a in [100]` and `c <= 102`, ends
  in `[OVERCONSTRAINT]` at the default limit for every solver. The same chain outside
  `if` and `foreach` is narrowed first and works. Raise the limit, e.g.
  `-set_random_limit 200000`, or write the constraint outside the `if`.
- With `-solver propagate`, a product of two fields (`a * b > 1`) can end in
  `randomize fail`: after a failed check only the fields of the violated constraints are
  drawn again, and the kept value of another field can leave no solution.
  `-solver retry` solves it.
- A model that no values satisfy and that only draws can show this ends in an error after
  up to three attempts (see Constraint solvers) of `-set_random_limit` draws each, so the
  time to the error is up to about three times that of a single attempt.

## License

PSSGen is released under the MIT License (see `LICENSE`). ANTLR is distributed under the
BSD 3-Clause License (see `antlr4/LICENSE.txt`); the native executable contains the ANTLR
runtime.
