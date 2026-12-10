package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * A constraint is solved over unbounded integers (docs/SUPPORT.md): a subscript, a
 * part-select bound and an argument of a function in a constraint are evaluated as eval
 * evaluates them, outside a constraint by PSS 3.1 Section 8.7. Each case has an operand
 * whose two values differ: with a and b of type bit[4], 15 and 1, (a + b) >> 1 is 8 over
 * unbounded integers; by Section 8.7 the shift has the type of its left operand, bit[4]
 * (Table 22), where 15 + 1 wraps to 0, so it is 0.
 */
class ConstraintSideTest {

	@TempDir
	Path tmp;

	private static final String HEAD = String.join("\n",
		"component pss_top {",
		"    function bit[4] id4(bit[4] p) {",
		"        return p;",
		"    }",
		"    action root_a {",
		"        bit[4] a = 15;",
		"        bit[4] b = 1;",
		"        list<int> l = {10, 11, 12, 13, 14, 15, 16, 17, 18};",
		"        bit[32] v = 0x1FFFF;",
		"        rand int x;",
		"        int y;",
		"");

	private static final String TAIL = String.join("\n",
		"        exec body C = \"\"\"x={{x}} y={{y}}\"\"\";",
		"    }",
		"}",
		"");

	/** The text test.s holds for the action with the given constraint and statement. */
	private String run(String constraint, String stmt) throws Exception {
		String pss = HEAD + "        constraint x == " + constraint + ";\n"
			+ "        exec post_solve { y = " + stmt + "; }\n" + TAIL;
		Path in = tmp.resolve("test.pss");
		Files.write(in, pss.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		String[] args = { "-seed", "1", in.toString(), "-o", out.toString(), "-root",
			"pss_top::root_a" };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		assertEquals(0, status, pss + "\n" + bo.toString("UTF-8"));
		return new String(Files.readAllBytes(out), StandardCharsets.UTF_8).trim();
	}

	/**
	 * A subscript (PSSMemberPathElemExpression.subscript): l[8] is 18 in the constraint;
	 * l[0] is 10 in the exec block.
	 */
	@Test
	void aSubscriptInAConstraintIsUnbounded() throws Exception {
		assertEquals("x=18 y=10", run("l[(a + b) >> 1]", "l[(a + b) >> 1]"));
	}

	/**
	 * A part-select bound (PSSRefPathExpression.bound): v[8:0] is 0x1FF, 511, in the
	 * constraint; v[0:0] is 1 in the exec block.
	 */
	@Test
	void aPartSelectBoundInAConstraintIsUnbounded() throws Exception {
		assertEquals("x=511 y=1", run("v[(a + b) >> 1 : 0]", "v[(a + b) >> 1 : 0]"));
	}

	/**
	 * An argument of a function (PSSMemberPathElemExpression.actual): 8, which the
	 * parameter of type bit[4] holds as 8, in the constraint; 0 in the exec block, where
	 * the argument is the source of an assignment to bit[4] (PSS 3.1 Table 23).
	 */
	@Test
	void anArgumentInAConstraintIsUnbounded() throws Exception {
		assertEquals("x=8 y=0", run("id4((a + b) >> 1)", "id4((a + b) >> 1)"));
	}
}
