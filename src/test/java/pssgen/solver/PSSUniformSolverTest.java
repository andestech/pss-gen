package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/** -solver uniform: each solution of a solve equally likely, else the retry solver. */
class PSSUniformSolverTest {

	@TempDir
	Path tmp;

	/** status, stdout (time prefix removed) and test.s of one generation of pss_top::root_a */
	private String[] run(String pss, String... options) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, pss.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<>(Arrays.asList(options));
		args.addAll(Arrays.asList(in.toString(), "-o", out.toString(), "-root", "pss_top::root_a"));
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String text = bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8).trim() : null;
		return new String[] { String.valueOf(status), text, testS };
	}

	/** A model whose root_a draws action draw_a n times; draw_a has fields and prints line. */
	private static String model(String fields, String line, int n) {
		return "enum e_e { A, B, C };\ncomponent pss_top {\n    action draw_a {\n" + fields + "\n        exec body ASM = \"\"\"" + line
			+ "\"\"\";\n    }\n    action root_a {\n        activity {\n            repeat (" + n
			+ ") { do draw_a; }\n        }\n    }\n}\n";
	}

	private static List<long[]> rows(String testS) {
		List<long[]> res = new ArrayList<>();
		for (String l : testS.split("\n")) {
			if (!l.trim().isEmpty())
				res.add(Arrays.stream(l.trim().split("\\s+")).mapToLong(Long::parseLong).toArray());
		}
		return res;
	}

	/** Chi-square of the counts of the rows against the even share of the solutions. */
	private static double chiSquare(List<long[]> rows, List<List<Long>> solutions) {
		Map<List<Long>, Integer> count = new HashMap<>();
		for (long[] r : rows) {
			List<Long> key = new ArrayList<>();
			for (long v : r)
				key.add(v);
			assertTrue(solutions.contains(key), "no solution: " + key);
			count.merge(key, 1, Integer::sum);
		}
		double even = (double) rows.size() / solutions.size(), chi = 0;
		for (List<Long> s : solutions) {
			int c = count.getOrDefault(s, 0);
			chi += (c - even) * (c - even) / even;
		}
		return chi;
	}

	private static final String LT = "        rand bit [3] a;\n        rand bit [3] b;\n        constraint a < b;";

	private static List<List<Long>> ltSolutions() {
		List<List<Long>> res = new ArrayList<>();
		for (long a = 0; a < 8; a++)
			for (long b = a + 1; b < 8; b++)
				res.add(List.of(a, b));
		return res;
	}

	/** Each pair of a < b is drawn with the same probability (bound: chi-square p = 0.001). */
	@Test
	void everySolutionOfALessThanIsEquallyLikely() throws Exception {
		String[] r = run(model(LT, "{{a}} {{b}}", 5600), "-solver", "uniform", "-seed", "1234", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		List<long[]> rows = rows(r[2]);
		assertEquals(5600, rows.size());
		assertTrue(chiSquare(rows, ltSolutions()) < 55.5);
		// P(a = 0) = 7/28
		long zero = rows.stream().filter(v -> v[0] == 0).count();
		assertEquals(0.25, zero / 5600.0, 4 * Math.sqrt(0.25 * 0.75 / 5600));
	}

	/** The retry solver draws a first, so that a = 0 comes far more often than 7/28. */
	@Test
	void theRetrySolverIsNotEven() throws Exception {
		String[] r = run(model(LT, "{{a}} {{b}}", 5600), "-solver", "retry", "-seed", "1234");
		assertEquals("0", r[0], r[1]);
		assertTrue(chiSquare(rows(r[2]), ltSolutions()) > 200);
	}

	@Test
	void everySolutionOfAChainIsEquallyLikely() throws Exception {
		String[] r = run(model("        rand bit [3] a;\n        rand bit [3] b;\n        rand bit [3] c;\n"
			+ "        constraint a < b;\n        constraint b < c;", "{{a}} {{b}} {{c}}", 5600), "-solver", "uniform",
			"-seed", "1234");
		assertEquals("0", r[0], r[1]);
		List<List<Long>> solutions = new ArrayList<>();
		for (long a = 0; a < 8; a++)
			for (long b = a + 1; b < 8; b++)
				for (long c = b + 1; c < 8; c++)
					solutions.add(List.of(a, b, c));
		assertTrue(chiSquare(rows(r[2]), solutions) < 93.2);
	}

	/** An equality computes one field from the other: the first draw is a solution. */
	@Test
	void anEqualityComputesAField() throws Exception {
		String[] r = run(model("        rand bit [16] a;\n        rand bit [16] b;\n        constraint a == b;",
			"{{a}} {{b}}", 200), "-solver", "uniform", "-seed", "1", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		java.util.Set<Long> seen = new java.util.HashSet<>();
		for (long[] v : rows(r[2])) {
			assertEquals(v[0], v[1]);
			seen.add(v[0]);
		}
		assertTrue(seen.size() > 190, "values spread over bit[16]: " + seen.size());
	}

	@Test
	void aSumAndADifferenceAreMet() throws Exception {
		String[] r = run(model("        rand bit [16] a;\n        rand bit [16] b;\n        constraint a + b == 1000;\n"
			+ "        constraint a - b > 500;", "{{a}} {{b}}", 300), "-solver", "uniform", "-seed", "2", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		for (long[] v : rows(r[2])) {
			assertEquals(1000, v[0] + v[1]);
			assertTrue(v[1] < 250, Arrays.toString(v));
		}
	}

	/** A signed field computed from an unsigned one: each of the 132 solutions equally likely. */
	@Test
	void aSignedFieldIsComputedFromAnUnsignedOne() throws Exception {
		String[] r = run(model("        rand int [8] a;\n        rand bit [8] b;\n        constraint a + b == 3;",
			"{{a}} {{b}}", 6600), "-solver", "uniform", "-seed", "3", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		List<List<Long>> solutions = new ArrayList<>();
		for (long b = 0; b <= 131; b++)
			solutions.add(List.of(3 - b, b));
		assertTrue(chiSquare(rows(r[2]), solutions) < 187);
	}

	@Test
	void aBoolFieldIsComputed() throws Exception {
		String[] r = run(model("        rand bool f;\n        rand bit [1] x;\n        constraint f == x;",
			"{{f}} {{x}}", 50), "-solver", "uniform", "-seed", "4", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		for (String l : r[2].split("\n")) {
			String[] v = l.trim().split("\\s+");
			assertEquals(v[0].equals("true") ? "1" : "0", v[1], l);
		}
	}

	@Test
	void theSameSeedGivesTheSameOutput() throws Exception {
		String pss = model(LT, "{{a}} {{b}}", 100);
		assertEquals(run(pss, "-solver", "uniform", "-seed", "9")[2], run(pss, "-solver", "uniform", "-seed", "9")[2]);
	}

	/** A division by a field that is 0 before the draws is read with the values drawn. */
	@Test
	void aDivisionByARandomFieldIsDrawn() throws Exception {
		String[] r = run(model("        rand bit [4] b;\n        rand bit [4] a;\n        constraint b in [1..4];\n"
			+ "        constraint a < 12 / b;", "{{a}} {{b}}", 50), "-solver", "uniform", "-seed", "7", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		for (long[] v : rows(r[2]))
			assertTrue(v[1] >= 1 && v[1] <= 4 && v[0] < 12 / v[1], Arrays.toString(v));
	}

	/**
	 * The consumer of a buffer solves its object again after the action that outputs it:
	 * it draws the attribute from the domain that the constraint of that action leaves it.
	 */
	@Test
	void aLaterSolveOfAFlowObjectKeepsAnEquality() throws Exception {
		String pss = "component pss_top {\n    buffer data_b { rand bit[4] v; }\n"
			+ "    action prod_a { output data_b o; exec body ASM = \"\"\"p {{o.v}}\"\"\"; }\n"
			+ "    action cons_a { input data_b i; exec body ASM = \"\"\"c {{i.v}}\"\"\"; }\n"
			+ "    action mid_a {\n        input data_b i;\n        output data_b o;\n"
			+ "        constraint o.v == 15 - i.v;\n        exec body ASM = \"\"\"m {{i.v}} {{o.v}}\"\"\";\n    }\n"
			+ "    action root_a {\n        prod_a p;\n        mid_a m;\n        cons_a c;\n"
			+ "        activity {\n            repeat (20) {\n                p;\n                m;\n                c;\n"
			+ "                bind p.o m.i;\n                bind m.o c.i;\n            }\n        }\n    }\n}\n";
		String[] r = run(pss, "-solver", "uniform", "-seed", "6", "-info");
		assertEquals("0", r[0], r[1]);
		assertFalse(r[1].contains("uniform solver:"), r[1]);
		String[] lines = r[2].split("\n");
		assertEquals(60, lines.length);
		for (int i = 0; i < lines.length; i += 3) {
			String[] p = lines[i].trim().split(" "), m = lines[i + 1].trim().split(" "), c = lines[i + 2].trim().split(" ");
			assertEquals(p[1], m[1], lines[i + 1]);
			assertEquals(15, Integer.parseInt(m[1]) + Integer.parseInt(m[2]), lines[i + 1]);
			assertEquals(m[2], c[1], lines[i + 2]);
		}
	}

	/**
	 * A solve outside the fragment of the uniform solver logs why and gets the output of
	 * -solver retry with the same seed.
	 */
	private void fallsBack(String fields, String line, String reason, String... options) throws Exception {
		String pss = model(fields, line, 20);
		List<String> uniform = new ArrayList<>(Arrays.asList("-solver", "uniform", "-seed", "5", "-info"));
		List<String> retry = new ArrayList<>(Arrays.asList("-solver", "retry", "-seed", "5"));
		uniform.addAll(Arrays.asList(options));
		retry.addAll(Arrays.asList(options));
		String[] u = run(pss, uniform.toArray(new String[0]));
		String[] r = run(pss, retry.toArray(new String[0]));
		assertTrue(u[1].contains("PSS-INFO: uniform solver: " + reason + "; solving with -solver retry"), u[1]);
		assertEquals(r[0], u[0], u[1]);
		assertEquals(r[2], u[2]);
	}

	@Test
	void aRandomStringFallsBack() throws Exception {
		fallsBack("        rand string s;\n        rand bit [4] x;\n        constraint s == \"a\" || x < 3;",
			"{{s}} {{x}}", "'pss_top.root_a.draw_a.s' is a random string field");
	}

	@Test
	void aRandomEnumFallsBack() throws Exception {
		fallsBack("        rand e_e e;\n        rand bit [4] x;\n        constraint e != A && x < 3;", "{{x}}",
			"'pss_top.root_a.draw_a.e' is a random enum field");
	}

	@Test
	void aPartSelectFallsBack() throws Exception {
		fallsBack("        rand bit [16] x;\n        constraint x[7:0] == 0x34;", "{{x}}",
			"'x[7:0]==52' reads the bits of the random field 'pss_top.root_a.draw_a.x'");
	}

	@Test
	void aModuloFallsBack() throws Exception {
		fallsBack("        rand bit [32] addr;\n        constraint addr % 4096 == 0;", "{{addr}}",
			"'addr%4096==0' reads the bits of the random field 'pss_top.root_a.draw_a.addr'");
	}

	@Test
	void aDefaultConstraintFallsBack() throws Exception {
		fallsBack("        rand bit [4] x;\n        constraint default x == 3;", "{{x}}", "a default constraint applies");
	}

	@Test
	void anIfConstraintFallsBack() throws Exception {
		fallsBack("        rand bit [4] x;\n        rand bit [4] y;\n        constraint if (x < 3) { y == 1; }",
			"{{x}} {{y}}", "'if (x<3)' is no comparison and no unique constraint");
	}

	@Test
	void anIndexThatReadsARandomFieldFallsBack() throws Exception {
		fallsBack("        rand bit [4] i;\n        rand array<bit[4], 4> arr;\n        constraint i < 4;\n"
			+ "        constraint arr[i] == 5;", "{{i}}", "'arr[i]' has an index that reads a random field");
	}

	/** No draw of the budget meets a product: the retry solver takes over. */
	@Test
	void runningOutOfDrawsFallsBack() throws Exception {
		fallsBack("        rand bit [16] a;\n        rand bit [16] b;\n        constraint a * b == 6;", "{{a}} {{b}}",
			"no draw met the constraints in 20 draws", "-set_random_limit", "20");
	}

	/** A constraint that reads no random field and does not hold sends the solve to the fallback at once. */
	@Test
	void aConstraintThatCannotHoldFallsBack() throws Exception {
		fallsBack("        bit [4] k = 2;\n        rand bit [4] x;\n        constraint k == 3;", "{{x}}",
			"'k==3' does not hold");
	}

	/** Constraints that the narrowing proves have no solution: retry reports them as it does alone. */
	@Test
	void anOverconstraintFallsBack() throws Exception {
		fallsBack("        rand bit [4] x;\n        constraint x > 5;\n        constraint x < 3;", "{{x}}",
			"'pss_top.root_a.draw_a.x' is over-constrained");
	}

	/** An int field as a whole constraint is no logical expression: retry reports it as it does alone. */
	@Test
	void anIntFieldAsAConstraintFallsBack() throws Exception {
		fallsBack("        rand bit [4] k;\n        constraint k;", "{{k}}",
			"PSSRefPathExpression.deduceDomain() is not implemented");
	}

	@Test
	void theOptionNamesTheSolvers() throws Exception {
		String[] r = run(model(LT, "{{a}}", 1), "-solver", "even");
		assertNotEquals("0", r[0]);
		assertTrue(r[1].contains("invalid value 'even' for option '-solver': expected uniform, retry or propagate"),
			r[1]);
	}
}
