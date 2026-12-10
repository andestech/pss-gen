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
 * #31, PSS 3.1 13.1.11 f): a default constraint under if / else, nested ifs included,
 * applies only in the branch its constant conditions select, on both solvers.
 */
class DefaultUnderIfTest {

	@TempDir
	Path tmp;

	private String generate(String solver, int seed) throws Exception {
		return generate("default_under_if.pss", solver, seed);
	}

	private String generate(String resource, String solver, int seed) throws Exception {
		Path in = tmp.resolve("test.pss");
		try (InputStream s = getClass().getResourceAsStream(resource)) {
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
		return new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
	}

	/** PSS 3.1 13.1.11 a): "The equality shall hold", also next to a hard constraint on the field. */
	@Test
	void aDefaultHoldsNextToAHardConstraintItAgreesWith() throws Exception {
		for (String solver : new String[] { "retry", "propagate" }) {
			for (int seed = 1; seed <= 10; seed++) {
				String text = generate("default_with_hard.pss", solver, seed);
				assertTrue(text.startsWith("x=10 b=3"), solver + " seed " + seed + ": " + text);
			}
		}
	}

	@Test
	void onlyTheSelectedBranchesDefaultsApply() throws Exception {
		for (String solver : new String[] { "retry", "propagate" }) {
			for (int seed = 1; seed <= 10; seed++) {
				String text = generate(solver, seed);
				assertTrue(text.startsWith("a=1 b=4 c="), solver + " seed " + seed + ": " + text);
				assertTrue(text.matches("(?s)a=1 b=4 c=[78].*"), solver + " seed " + seed + ": " + text);
			}
		}
	}
}
