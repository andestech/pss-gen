package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * Which constraints of a traversed action decide on its component context alone (PSS 3.1
 * Section 13.4.5): such a constraint is decided per candidate before the solve and is
 * logged as the comp domain; any other one is left to the solve with the context. A
 * constraint that reads a field the solve draws, a method of a random collection
 * included, is never decided alone, and neither is one whose evaluation with some
 * candidate fails.
 */
class ComponentFilterTest {

	@TempDir
	Path tmp;

	/** What one generation produced: its exit status, its messages and the lines of test.s. */
	private static final class Result {
		private final int status;
		private final String log;
		private final List<String> lines;

		Result(int status, String log, List<String> lines) {
			this.status = status;
			this.log = log;
			this.lines = lines;
		}

		int status() {
			return status;
		}

		String log() {
			return log;
		}

		List<String> lines() {
			return lines;
		}
	}

	/** Runs a model with three sub_c instances, tags 0, 3 and 2, whose root traverses sub_c::A four times. */
	private Result run(String... action) throws Exception {
		String src = String.join("\n",
			"component sub_c {",
			"    int tag;",
			"    int d;",
			"    action A {",
			String.join("\n", action),
			"    }",
			"}",
			"component pss_top {",
			"    sub_c s1, s2, s3;",
			"    exec init_down {",
			"        s1.tag = 0; s2.tag = 3; s3.tag = 2;",
			"        s1.d = 0; s2.d = 2; s3.d = 5;",
			"    }",
			"    action root_a {",
			"        activity { repeat (4) { do sub_c::A; } }",
			"    }",
			"}",
			"");
		Path in = tmp.resolve("test.pss");
		Path out = tmp.resolve("test.s");
		Files.write(in, src.getBytes(StandardCharsets.UTF_8));
		Files.deleteIfExists(out);
		ByteArrayOutputStream log = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(log, true, StandardCharsets.UTF_8)) {
			status = PSSGenMain.run(new String[] { "-info", "-seed", "7", in.toString(), "-o", out.toString(),
				"-root", "pss_top::root_a" }, o, o);
		}
		List<String> lines = new ArrayList<String>();
		if (Files.exists(out)) {
			for (String l : Files.readAllLines(out, StandardCharsets.UTF_8)) {
				if (l.contains("A tag="))
					lines.add(l.trim());
			}
		}
		return new Result(status, log.toString(StandardCharsets.UTF_8), lines);
	}

	private static final Pattern LINE = Pattern.compile("A tag=(\\d+) ra=(\\d+),(\\d+),(\\d+)");

	/** The tag and the three elements of each line. */
	private static List<int[]> values(Result r) {
		List<int[]> res = new ArrayList<int[]>();
		for (String l : r.lines()) {
			Matcher m = LINE.matcher(l);
			assertTrue(m.find(), l);
			res.add(new int[] { Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
				Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)) });
		}
		assertEquals(4, res.size(), r.log());
		return res;
	}

	private static final String RA = String.join("\n",
		"        rand array<bit[8], 3> ra;",
		"        constraint foreach (ra[j]) { ra[j] in [0..3]; }",
		"        exec body ASM = \"\"\"A tag={{comp.tag}} ra={{ra[0]}},{{ra[1]}},{{ra[2]}}\"\"\";");

	@Test
	void aConstraintOnCompAloneIsDecidedPerCandidate() throws Exception {
		Result r = run(RA, "        constraint comp.tag > 1;");
		assertEquals(0, r.status(), r.log());
		assertTrue(r.log().contains("comp domain: { pss_top.s2, pss_top.s3 }"), r.log());
		for (int[] v : values(r))
			assertTrue(v[0] > 1, r.lines().toString());
	}

	@Test
	void theSumOfARandomArrayIsLeftToTheSolve() throws Exception {
		Result r = run(RA, "        constraint ra.sum() == comp.tag;");
		assertEquals(0, r.status(), r.log());
		assertFalse(r.log().contains("comp domain:"), r.log());
		for (int[] v : values(r))
			assertEquals(v[0], v[1] + v[2] + v[3], r.lines().toString());
	}

	@Test
	void theSetAndTheListOfARandomArrayAreLeftToTheSolve() throws Exception {
		for (String method : List.of("to_set", "to_list")) {
			Result r = run(RA, "        constraint comp.tag in ra." + method + "();");
			assertEquals(0, r.status(), r.log());
			assertFalse(r.log().contains("comp domain:"), method + "\n" + r.log());
			for (int[] v : values(r))
				assertTrue(v[0] == v[1] || v[0] == v[2] || v[0] == v[3], method + " " + r.lines());
		}
	}

	@Test
	void theSetOfARandomListIsLeftToTheSolve() throws Exception {
		Result r = run(
			"        rand list<bit[8]> ra;",
			"        exec pre_solve { ra.push_back(0); ra.push_back(0); ra.push_back(0); }",
			"        constraint foreach (ra[j]) { ra[j] in [0..3]; }",
			"        constraint comp.tag in ra.to_set();",
			"        exec body ASM = \"\"\"A tag={{comp.tag}} ra={{ra[0]}},{{ra[1]}},{{ra[2]}}\"\"\";");
		assertEquals(0, r.status(), r.log());
		assertFalse(r.log().contains("comp domain:"), r.log());
		for (int[] v : values(r))
			assertTrue(v[0] == v[1] || v[0] == v[2] || v[0] == v[3], r.lines().toString());
	}

	/**
	 * '10 / comp.d == 5' cannot be evaluated with s1, whose d is 0, so it is left to the
	 * solve; 'comp.d != 0', first, is decided alone and gives up s1, and the solve with s2
	 * or s3 decides the other one.
	 */
	@Test
	void aConstraintThatFailsWithACandidateIsLeftToTheSolve() throws Exception {
		Result r = run(RA, "        constraint comp.d != 0;", "        constraint 10 / comp.d == 5;");
		assertEquals(0, r.status(), r.log());
		assertTrue(r.log().contains("comp domain: { pss_top.s2, pss_top.s3 }"), r.log());
		for (int[] v : values(r))
			assertEquals(3, v[0], r.lines().toString());
	}
}
