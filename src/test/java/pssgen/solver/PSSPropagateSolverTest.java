package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/** -solver propagate: domains narrowed before the first draw, re-draws of violated variables only. */
class PSSPropagateSolverTest {

	@TempDir
	Path tmp;

	/** status, stdout (time prefix removed) and test.s of one generation of root_a's fields */
	private String[] run(String fields, String template, String... options) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, ("component pss_top {\n    action root_a {\n" + fields + "\n        exec body ASM = \"\"\"\n"
			+ template + "\n\"\"\";\n    }\n}\n").getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<>(Arrays.asList(options));
		if (!args.contains("-solver"))
			args.addAll(Arrays.asList("-solver", "propagate"));
		args.addAll(Arrays.asList(in.toString(), "-o", out.toString()));
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String text = bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8).trim() : null;
		return new String[] { String.valueOf(status), text, testS };
	}

	private static long[] numbers(String s) {
		return Arrays.stream(s.trim().split("\\s+")).mapToLong(Long::parseLong).toArray();
	}

	@Test
	void sumNarrowsBothSides() throws Exception {
		String[] r = run("        rand bit [8] a;\n        rand bit [8] b;\n        constraint a + b == 400;", "{{a}} {{b}}", "-info");
		assertEquals("0", r[0], r[1]);
		assertTrue(r[1].contains("PSS-INFO: a domain: {145..255}\n"), r[1]);
		assertTrue(r[1].contains("PSS-INFO: b domain: {145..255}\n"), r[1]);
		long[] v = numbers(r[2]);
		assertEquals(400, v[0] + v[1]);
	}

	@Test
	void uniqueTakesTheValuesOfTheOtherOperands() throws Exception {
		// PSS 3.1 Section 13.1.10: a, pinned to 2, and the field k, 1, leave b and c 0 and 3.
		String[] r = run("        rand bit [2] a;\n        rand bit [2] b;\n        rand bit [2] c;\n        bit [2] k = 1;\n"
			+ "        constraint unique {a, b, c, k};\n        constraint a == 2;", "{{a}} {{b}} {{c}}", "-info");
		assertEquals("0", r[0], r[1]);
		assertTrue(r[1].contains("PSS-INFO: a domain: {2}\n"), r[1]);
		assertTrue(r[1].contains("PSS-INFO: b domain: {0, 3}\n"), r[1]);
		assertTrue(r[1].contains("PSS-INFO: c domain: {0, 3}\n"), r[1]);
		assertTrue(r[2].equals("2 0 3") || r[2].equals("2 3 0"), r[2]);
	}

	@Test
	void uniqueOnEveryValueOfTheTypeIsSolvedInOneDraw() throws Exception {
		String[] r = run("        rand bit [3] a[8];\n        constraint unique a;",
			"{{a[0]}} {{a[1]}} {{a[2]}} {{a[3]}} {{a[4]}} {{a[5]}} {{a[6]}} {{a[7]}}");
		assertEquals("0", r[0], r[1]);
		long[] v = numbers(r[2]);
		Arrays.sort(v);
		assertArrayEquals(new long[] { 0, 1, 2, 3, 4, 5, 6, 7 }, v);
	}

	@Test
	void uniqueOfTwoOperandsWithOneValueIsOverConstrained() throws Exception {
		String[] r = run("        rand bit [4] x;\n        rand bit [4] y;\n        constraint unique {x, y};\n"
			+ "        constraint x == 3;\n        constraint y == 3;", "{{x}} {{y}}");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-ERROR: [OVERCONSTRAINT] 'pss_top.root_a.y' is over-constrained"), r[1]);
	}

	@Test
	void uniqueStartsFromTheDomainThatAForeachLeaves() throws Exception {
		// The foreach constraint is no comparison of the propagator: the elements get its
		// domain after the first draw, and the six values below 6 are then taken once each.
		String[] r = run("        rand bit [4] e[6];\n        constraint unique e;\n        constraint foreach (e[i]) e[i] < 6;",
			"{{e[0]}} {{e[1]}} {{e[2]}} {{e[3]}} {{e[4]}} {{e[5]}}");
		assertEquals("0", r[0], r[1]);
		long[] v = numbers(r[2]);
		Arrays.sort(v);
		assertArrayEquals(new long[] { 0, 1, 2, 3, 4, 5 }, v);
	}

	@Test
	void chainNarrowsToTheOnlyRoom() throws Exception {
		String[] r = run("        rand bit [2] a;\n        rand bit [2] b;\n        rand bit [2] c;\n        rand bit [2] d;\n"
			+ "        constraint a < b && b < c;\n        constraint c < d;", "{{a}} {{b}} {{c}} {{d}}", "-info");
		assertEquals("0", r[0], r[1]);
		assertEquals("0 1 2 3", r[2]);
		assertTrue(r[1].contains("PSS-INFO: a domain: {0}\n"), r[1]);
	}

	@Test
	void inListAndReversedComparison() throws Exception {
		String[] r = run("        rand bit [4] x;\n        rand bit [4] y;\n        constraint x in [3, 7..9];\n"
			+ "        constraint 8 > y;\n        constraint y + 1 == x;", "{{x}} {{y}}", "-info");
		assertEquals("0", r[0], r[1]);
		// bounds, not holes: x keeps 3 and 7..8; y gets the bounds 2..7 of x - 1
		assertTrue(r[1].contains("PSS-INFO: x domain: {3, 7..8}\n"), r[1]);
		assertTrue(r[1].contains("PSS-INFO: y domain: {2..7}\n"), r[1]);
		long[] v = numbers(r[2]);
		assertEquals(v[0], v[1] + 1);
	}

	@Test
	void equalityOfTwoWideFieldsTakesOneDraw() throws Exception {
		String[] r = run("        rand bit [16] a;\n        rand bit [16] b;\n        constraint a == b;", "{{a}} {{b}}", "-debug");
		assertEquals("0", r[0], r[1]);
		assertTrue(r[1].contains("PSS-DEBUG: solve iteration: 1\n"), r[1]);
		long[] v = numbers(r[2]);
		assertEquals(v[0], v[1]);
	}

	@Test
	void emptyDomainIsOverconstrainedBeforeAnyDraw() throws Exception {
		String[] r = run("        rand bit [4] x;\n        rand bit [4] y;\n        constraint x + y > 40;", "{{x}}");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-ERROR: [OVERCONSTRAINT] "), r[1]);
		assertNull(r[2]);
	}

	@Test
	void onlyTheVariablesOfViolatedConstraintsAreDrawnAgain() throws Exception {
		for (int seed = 1; seed <= 5; seed++) {
			String[] r = run("        rand bit [3] a;\n        rand bit [3] b;\n        rand bit [4] c;\n"
				+ "        constraint a * b == 6;\n        constraint c == 5;", "{{a}} {{b}} {{c}}", "-debug_random", "-seed",
				String.valueOf(seed));
			assertEquals("0", r[0], r[1]);
			// c: once in the full first draw and once in its sequential draw, never again;
			// a (no linear comparison): once in each round
			assertEquals(2, count(r[1], "c' = "), r[1]);
			int rounds = Integer.parseInt(find(r[1], "solve iteration: (\\d+)"));
			assertEquals(rounds, count(r[1], "a' = "), r[1]);
			long[] v = numbers(r[2]);
			assertEquals(6, v[0] * v[1]);
		}
	}

	@Test
	void stringsAndIfConstraintsGetTheDeducedDomains() throws Exception {
		String[] r = run("        rand string s;\n        rand int data;\n        int flag = 1;\n"
			+ "        constraint s == \"hello\";\n        constraint { if (flag == 1) data == 100; else data == 200; }",
			"{{s}} {{data}}", "-set_random_limit", "5");
		assertEquals("0", r[0], r[1]);
		assertEquals("hello 100", r[2]);
	}

	@Test
	void unknownSolverIsAnOptionError() throws Exception {
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(new String[] { "-solver", "exact", "x.pss", "-o", "x.s" }, o, o);
		}
		assertEquals(1, status);
		assertTrue(bo.toString("UTF-8").contains("PSS-ERROR: [OPT] invalid value 'exact' for option '-solver': expected uniform, retry or propagate"));
	}

	@Test
	void chainInsideIfIsSolved() throws Exception {
		// b and c are not narrowed before the first draw; a draw of c leaves no value for b
		for (int seed = 1; seed <= 40; seed++) {
			String[] r = run("        rand bool en;\n        rand bit [2] a;\n        rand bit [2] b;\n        rand bit [2] c;\n"
				+ "        constraint en == true;\n        constraint a == 1;\n        constraint { if (en) { a < b; b < c; } }",
				"{{a}} {{b}} {{c}}", "-seed", String.valueOf(seed));
			assertEquals("0", r[0], "seed " + seed + ": " + r[1]);
			assertEquals("1 2 3", r[2], "seed " + seed);
		}
	}

	@Test
	void chainOverTheElementsOfAnArrayIsSolved() throws Exception {
		for (int seed = 1; seed <= 40; seed++) {
			String[] r = run("        rand bit [2] arr[4];\n"
				+ "        constraint { foreach (arr[i]) { if (i > 0) { arr[i - 1] < arr[i]; } } }",
				"{{arr[0]}} {{arr[1]}} {{arr[2]}} {{arr[3]}}", "-seed", String.valueOf(seed));
			assertEquals("0", r[0], "seed " + seed + ": " + r[1]);
			assertEquals("0 1 2 3", r[2], "seed " + seed);
		}
	}

	@Test
	void seedThatSolvedAChainInsideIfKeepsItsOutput() throws Exception {
		String fields = "        rand bool en;\n        rand bit [3] a;\n        rand bit [3] b;\n        rand bit [3] c;\n"
			+ "        rand bit [3] d;\n        constraint { if (en) { a < b; b < c; } else { a > b; b > c; } }\n"
			+ "        constraint d > a;";
		String[][] expected = { { "1", "false 4 1 0 5" }, { "2", "true 0 5 6 5" }, { "3", "true 4 5 7 6" },
			{ "5", "true 0 1 6 3" }, { "8", "true 2 4 7 4" } };
		for (String[] e : expected) {
			String[] r = run(fields, "{{en}} {{a}} {{b}} {{c}} {{d}}", "-seed", e[0]);
			assertEquals("0", r[0], r[1]);
			assertEquals(e[1], r[2], "seed " + e[0]);
		}
	}

	@Test
	void chainInsideIfThatNoValuesSatisfyIsOverconstrained() throws Exception {
		String[] r = run("        rand bool en;\n        rand bit [2] a;\n        rand bit [2] b;\n        rand bit [2] c;\n"
			+ "        constraint en == true;\n        constraint a == 2;\n        constraint { if (en) { a < b; b < c; } }",
			"{{a}} {{b}} {{c}}");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-ERROR: [OVERCONSTRAINT] 'pss_top.root_a."), r[1]);
		assertNull(r[2]);
	}

	private static int count(String text, String what) {
		int n = 0;
		for (int i = text.indexOf(what); i >= 0; i = text.indexOf(what, i + 1))
			n++;
		return n;
	}

	private static String find(String text, String re) {
		Matcher m = Pattern.compile(re).matcher(text);
		assertTrue(m.find(), text);
		return m.group(1);
	}

	@Test
	void anInListWhoseItemsOverlapIsNarrowedOnce() throws Exception {
		// 20 lies in 1..1000: each join of the list repeats it, without a new value
		for (String solver : new String[] { "propagate", "uniform" }) {
			String[] r = assertTimeoutPreemptively(java.time.Duration.ofSeconds(20),
				() -> run("        rand bit [32] x;\n        constraint x in [1..1000, 20];", "{{x}}", "-info", "-solver", solver));
			assertEquals("0", r[0], r[1]);
			long v = numbers(r[2])[0];
			assertTrue(v >= 1 && v <= 1000, r[2]);
		}
	}
}
