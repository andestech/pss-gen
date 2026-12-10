package pssgen.cli;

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

/**
 * A generation run in this JVM whose function calls or action traversals nest deeper
 * than the stack of the Java VM holds ends with exit status 1 and a PSS-ERROR, as the
 * command line does, and the next generation in the JVM is not touched by it.
 */
class StackEndTest {

	@TempDir
	Path tmp;

	/** exit status, stdout and stderr in one text, and test.s (null if not written) */
	private String[] run(String root) throws Exception {
		Path in = tmp.resolve("test.pss");
		try (InputStream s = getClass().getResourceAsStream("stack_end/test.pss")) {
			assertNotNull(s);
			Files.copy(s, in, StandardCopyOption.REPLACE_EXISTING);
		}
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		String[] args = { in.toString(), "-o", out.toString(), "-root", "pss_top::" + root };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		String testS = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8) : null;
		return new String[] { String.valueOf(status), bo.toString("UTF-8"), testS };
	}

	@Test
	void endlessFunctionRecursionIsAnError() throws Exception {
		String[] r = run("root_a");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-ERROR: [STACK] "), r[1]);
		assertTrue(r[1].contains(":4:11: The call of function 'loop_f' uses up the stack of the Java VM"), r[1]);
		assertTrue(r[1].contains(", open traversals of sub-actions: 0); a recursion that ends needs a larger stack"),
			r[1]);
		assertFalse(r[1].contains("StackOverflowError"), r[1]);
		assertNull(r[2]);
	}

	@Test
	void endlessTraversalIsAnError() throws Exception {
		String[] r = run("root_c");
		assertEquals("1", r[0], r[1]);
		assertTrue(r[1].contains("PSS-ERROR: [STACK] The traversal of action 'rec_a' uses up the stack of the Java VM"
			+ " (open function calls: 0, open traversals of sub-actions: "), r[1]);
		assertNull(r[2]);
	}

	@Test
	void theNextRunIsNotTouched() throws Exception {
		assertEquals("1", run("root_a")[0]);
		String[] r = run("root_b");
		assertEquals("0", r[0], r[1]);
		assertEquals("t = 1275\n", r[2], r[1]);
	}
}
