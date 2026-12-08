package pssgen.activity;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * When the sub-actions of an activity are solved relative to the expressions of its
 * control statements (PSS 3.1 Section 11.3.1.1 a), 13.4.8), and that their exec body
 * blocks are emitted in the order they were solved in.
 */
class ActivityOrderTest {

	@TempDir
	Path tmp;

	private static final Pattern SOLVE = Pattern.compile("(?m)^PSS-INFO: solve action '(\\w+)'$");

	/** exit status, stdout without the elapsed-time prefix, and test.s (null if not written) */
	private String[] run(String name, int seed, String... options) throws Exception {
		Path in = tmp.resolve("test.pss");
		try (InputStream s = getClass().getResourceAsStream(name + ".pss")) {
			assertNotNull(s, name);
			Files.copy(s, in, StandardCopyOption.REPLACE_EXISTING);
		}
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<>(Arrays.asList(options));
		args.addAll(Arrays.asList("-info", "-seed", String.valueOf(seed), in.toString(), "-o", out.toString(), "-root",
			"pss_top::root_a"));
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String text = bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8) : null;
		return new String[] { String.valueOf(status), text, testS };
	}

	@Test
	void subActionsSolvedForAReadKeepTheirPlaceInFrontOfAnInferredProducer() throws Exception {
		for (int seed = 1; seed <= 12; seed++) {
			String[] r = run("read_before_inferred", seed);
			assertEquals("0", r[0], r[1]);
			List<String> solved = new ArrayList<String>();
			Matcher m = SOLVE.matcher(r[1]);
			while (m.find()) {
				if (!m.group(1).equals("root_a"))
					solved.add(m.group(1));
			}
			assertEquals(String.join("\n", solved) + "\n", r[2], "seed " + seed + "\n" + r[1]);
			// the producer inferred for cons_a is traversed right in front of it
			assertEquals("leaf_a\nmark_a\nprod_a\ncons_a\n", r[2], "seed " + seed + "\n" + r[1]);
		}
	}

	@Test
	void readBehindAnInferredTraversalDoesNotReadAnEarlierTraversal() throws Exception {
		String[] r = run("read_behind_inferred", 1);
		assertEquals("1", r[0], r[1]);
		String[] out = r[1].split("\n");
		assertTrue(out[out.length - 1].matches("PSS-ERROR: \\[PSSMemberPathElemExpression\\] \\S*test\\.pss:32:16: a\\.x is not defined\\."),
				r[1]);
	}

	@Test
	void literalCountAndWeightLeaveTheSolveWhereItWas() throws Exception {
		// the values are those that the retry solver draws with this seed
		String[] r = run("literal_count", 1, "-solver", "retry");
		assertEquals("0", r[0], r[1]);
		assertEquals("rnd_a 99755\nprint_s: A\nprint_s: B\nprint_s: B\nrnd_a 43708\n", r[2], r[1]);
	}
}
