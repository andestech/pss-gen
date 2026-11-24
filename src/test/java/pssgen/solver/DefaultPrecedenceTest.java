package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * #50, PSS 3.1 13.1.11 b), d) and e): default disable and the precedence between
 * default constraints (higher-level context, later declaration), for the default
 * constraints of actions, with blocks, struct types and flow object types, on both
 * solvers.
 */
class DefaultPrecedenceTest {

	@TempDir
	Path tmp;

	private String[] generate(String solver, int seed) throws Exception {
		Path in = tmp.resolve("test.pss");
		try (InputStream s = getClass().getResourceAsStream("default_precedence.pss")) {
			assertNotNull(s);
			Files.copy(s, in, StandardCopyOption.REPLACE_EXISTING);
		}
		Path out = tmp.resolve("test.s");
		String[] args = { "-solver", solver, "-seed", String.valueOf(seed), in.toString(), "-o", out.toString(),
			"-root", "pss_top::root_a" };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		assertEquals(0, status, bo.toString("UTF-8"));
		return new String(Files.readAllBytes(out), StandardCharsets.UTF_8).split("\n");
	}

	@Test
	void theHighestContextAndTheLatestConstraintDecide() throws Exception {
		for (String solver : new String[] { "retry", "propagate" }) {
			for (int seed = 1; seed <= 10; seed++) {
				String[] line = generate(solver, seed);
				String at = solver + " seed " + seed + ": " + String.join(" | ", line);
				assertEquals(7, line.length, at);
				// d) 1): the with block overrides the action type; b): or disables its default
				assertEquals("en=0", line[0], at);
				assertTrue(line[1].matches("en=[34]"), at);
				assertEquals("en=1", line[2], at);
				// d) 3): the later default; a disable leaves the plain constraint
				assertTrue(line[3].matches("a=2 b=[56]"), at);
				// Example 154, e) for the disable on s3, and the elements of an array of structs
				assertTrue(line[4].matches("s1=0 s2=2,3 s3=(1,[23]|2,3) arr=0,1"), at);
				// h): the default of the producer replaces the one of the flow object type,
				// and the consumer disables that one, so the defaults through the two
				// references are aligned; the other type default holds through both
				assertEquals("send=9,5", line[5], at);
				assertEquals("disp=9,5", line[6], at);
			}
		}
	}
}
