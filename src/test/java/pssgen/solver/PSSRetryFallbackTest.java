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

/**
 * -solver retry: retry first, propagate when retry fails, retry with an empty domain as a
 * failed draw when propagate fails too, and the failure of the first attempt when all fail.
 */
class PSSRetryFallbackTest {

	@TempDir
	Path tmp;

	/** status, stdout (time prefix removed), test.s and raw stdout of one generation of root_a's fields */
	private String[] run(String fields, String template, String... options) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, ("component pss_top {\n    action root_a {\n" + fields + "\n        exec body ASM = \"\"\"\n"
			+ template + "\n\"\"\";\n    }\n}\n").getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<>(Arrays.asList("-solver", "retry"));
		args.addAll(Arrays.asList(options));
		args.addAll(Arrays.asList(in.toString(), "-o", out.toString()));
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String raw = bo.toString("UTF-8");
		String text = raw.replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8).trim() : null;
		return new String[] { String.valueOf(status), text, testS, raw };
	}

	@Test
	void retryFailureIsSolvedByPropagate() throws Exception {
		// retry empties the domain of a whenever its first draw of b is 0
		int fallbacks = 0;
		for (int seed = 1; seed <= 40; seed++) {
			String[] r = run("        rand bit [3] a;\n        rand bit [3] b;\n        constraint a < b;", "{{a}} {{b}}",
				"-info", "-seed", String.valueOf(seed));
			assertEquals("0", r[0], r[1]);
			String[] v = r[2].split(" ");
			assertTrue(Integer.parseInt(v[0]) < Integer.parseInt(v[1]), r[2]);
			if (r[1].contains("PSS-INFO: retry solver: 'pss_top.root_a.a' is over-constrained; solving again with -solver propagate\n"))
				fallbacks++;
		}
		assertTrue(fallbacks > 0);
	}

	@Test
	void modelThatRetrySolvesKeepsTheRetryOutput() throws Exception {
		String fields = "        rand bit [16] a;\n        rand bit [16] b;\n        constraint a < b;";
		String[] expected = { "40120 63821", "47386 49967", "1530 59172" };
		for (int seed = 1; seed <= 3; seed++) {
			String[] r = run(fields, "{{a}} {{b}}", "-info", "-seed", String.valueOf(seed));
			assertEquals("0", r[0], r[1]);
			assertEquals(expected[seed - 1], r[2]);
			assertFalse(r[1].contains("retry solver:"), r[1]);
		}
	}

	@Test
	void whenBothFailTheRetryFailureIsReported() throws Exception {
		// propagate alone reports OVERCONSTRAINT on y; -solver retry reports what its first attempt reported
		String[] r = run("        rand bit [4] x;\n        rand bit [4] y;\n        constraint x + y > 40;", "{{x}}", "-info");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-INFO: retry solver: randomize fail; solving again with -solver propagate\n"), r[1]);
		assertTrue(r[1].endsWith("PSS-ERROR: [RANDOMIZE] " + tmp.resolve("test.pss") + ":5:19: randomize fail in the solve of"
			+ " 'pss_top.root_a': the values of the last draw do not satisfy 'x+y>40'\n"), r[1]);
		assertFalse(r[1].contains("OVERCONSTRAINT"), r[1]);
		assertNull(r[2]);
	}

	@Test
	void anEmptyDomainOfRetryIsReportedWithTheTimeOfTheSecondAttempt() throws Exception {
		String[] r = run("        rand bit [3] a;\n        rand bit [3] b;\n        constraint a < b;\n        constraint b == 0;",
			"{{a}}", "-info");
		assertEquals("1", r[0], r[1]);
		Matcher info = Pattern.compile("(?m)^\\[(\\d+\\.\\d{3})s\\] PSS-INFO: retry solver: ").matcher(r[3]);
		Matcher error = Pattern.compile("(?m)^\\[(\\d+\\.\\d{3})s\\] PSS-ERROR: \\[OVERCONSTRAINT\\] ").matcher(r[3]);
		assertTrue(info.find(), r[3]);
		assertTrue(error.find(), r[3]);
		assertTrue(Double.parseDouble(error.group(1)) >= Double.parseDouble(info.group(1)), r[3]);
		assertNull(r[2]);
	}

	private static final String BITS = "        rand bit [2] a;\n        rand bit [2] b;\n        rand bit [2] c;\n";
	/** the only solution is 1 2 3 */
	private static final String IF_CHAIN = "        rand bool en;\n" + BITS
		+ "        constraint en == true;\n        constraint a == 1;\n        constraint { if (en) { a < b; b < c; } }";
	/** the only solution is 0 1 2 3 */
	private static final String FOREACH_CHAIN = "        rand bit [2] arr[4];\n"
		+ "        constraint { foreach (arr[i]) { if (i > 0) { arr[i - 1] < arr[i]; } } }";
	/** the only solution is 1 2 3 */
	private static final String PRODUCT_CHAIN = BITS
		+ "        constraint a == 1;\n        constraint a < b * b;\n        constraint b < c;\n        constraint a * b > 1;";

	private void assertSolved(String fields, String template, String expected) throws Exception {
		for (int seed = 1; seed <= 40; seed++) {
			String[] r = run(fields, template, "-seed", String.valueOf(seed));
			assertEquals("0", r[0], "seed " + seed + ": " + r[1]);
			assertEquals(expected, r[2], "seed " + seed);
		}
	}

	@Test
	void chainOfComparisonsThatShareAFieldIsSolved() throws Exception {
		assertSolved(BITS + "        constraint a == 1;\n        constraint { a < b; b < c; }", "{{a}} {{b}} {{c}}", "1 2 3");
	}

	@Test
	void chainInsideIfIsSolved() throws Exception {
		assertSolved(IF_CHAIN, "{{a}} {{b}} {{c}}", "1 2 3");
	}

	@Test
	void chainOverTheElementsOfAnArrayIsSolved() throws Exception {
		assertSolved(FOREACH_CHAIN, "{{arr[0]}} {{arr[1]}} {{arr[2]}} {{arr[3]}}", "0 1 2 3");
	}

	@Test
	void chainWithProductsIsSolved() throws Exception {
		assertSolved(PRODUCT_CHAIN, "{{a}} {{b}} {{c}}", "1 2 3");
	}

	@Test
	void modelThatPropagateSolvesKeepsThePropagateOutput() throws Exception {
		// retry empties a domain on each of these seeds; the values are those of the second attempt
		String[] expected = { "1 2 3", "1 2 3", "1 2 3", "0 1 3", "0 2 3", "1 2 3", "1 2 3", "0 2 3" };
		for (int seed = 1; seed <= expected.length; seed++) {
			String[] r = run(BITS + "        constraint a < b;\n        constraint b < c;", "{{a}} {{b}} {{c}}", "-seed",
				String.valueOf(seed));
			assertEquals("0", r[0], r[1]);
			assertEquals(expected[seed - 1], r[2], "seed " + seed);
		}
	}

	@Test
	void seedThatSolvedAChainInsideIfKeepsItsOutput() throws Exception {
		String fields = "        rand bool en;\n        rand bit [3] a;\n        rand bit [3] b;\n        rand bit [3] c;\n"
			+ "        rand bit [3] d;\n        constraint { if (en) { a < b; b < c; } else { a > b; b > c; } }\n"
			+ "        constraint d > a;";
		String[][] expected = { { "2", "true 0 5 6 5" }, { "8", "true 0 3 4 2" } };
		for (String[] e : expected) {
			String[] r = run(fields, "{{en}} {{a}} {{b}} {{c}} {{d}}", "-seed", e[0]);
			assertEquals("0", r[0], r[1]);
			assertEquals(e[1], r[2], "seed " + e[0]);
		}
	}

	@Test
	void chainThatNoValuesSatisfyEndsInTheErrorOfRetry() throws Exception {
		for (int seed = 1; seed <= 5; seed++) {
			String[] r = run(IF_CHAIN.replace("a == 1", "a == 2"), "{{a}} {{b}} {{c}}", "-seed", String.valueOf(seed));
			assertEquals("1", r[0], r[1]);
			assertTrue(r[1].contains("PSS-ERROR: [OVERCONSTRAINT] 'pss_top.root_a."), r[1]);
			assertNull(r[2]);
		}
	}

	@Test
	void productsThatNoValuesSatisfyEndInRandomizeFail() throws Exception {
		String[] r = run("        rand bit [3] x;\n        rand bit [3] y;\n        rand bit [3] z;\n        constraint x == 1;\n"
			+ "        constraint x + 1 < y;\n        constraint y * 2 < z;\n        constraint z != 7;", "{{x}} {{y}} {{z}}");
		assertEquals("1", r[0], r[1]);
		// one of the three constraints that a draw can fail, at its own line
		String fail = ": randomize fail in the solve of 'pss_top.root_a': the values of the last draw do not satisfy ";
		String named = "(7:19" + fail + "'x\\+1<y'|8:19" + fail + "'y\\*2<z'|9:19" + fail + "'z!=7')\n";
		assertTrue(java.util.regex.Pattern.compile("PSS-ERROR: \\[RANDOMIZE\\] \\S*test\\.pss:" + named).matcher(r[1]).find(), r[1]);
		assertNull(r[2]);
	}
}
