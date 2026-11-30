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
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSException;
import pssgen.util.PSSRun;

/**
 * PSS 3.1 13.1.11 h): the comparison of the default constraints in effect through two
 * references to one flow object (PSSFlowDefaults.compare), as it is applied to the
 * references a bind statement makes refer to one object once the activity holding the
 * bind is evaluated, to the references in the scenario before a solve, and to the
 * candidate action types by the inference of a producer.
 */
class FlowDefaultsCompareTest {

	@TempDir
	Path tmp;

	/** status and output of one run */
	private static final class Result {
		final int status;
		final String out;
		final String asm;

		Result(int status, String out, String asm) {
			this.status = status;
			this.out = out;
			this.asm = asm;
		}
	}

	/**
	 * Runs a producer and a consumer of one buffer, bound to each other, with the given
	 * constraints added to each action.
	 */
	private Result run(String send, String display) throws Exception {
		String src = String.join("\n",
			"component pss_top {",
			"    struct inner_s {",
			"        rand bit[8] x;",
			"        constraint default x == 5;",
			"    }",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"        rand inner_s s;",
			"        rand array<bit[8], 2> arr;",
			"        constraint arr[0] == 0;",
			"    }",
			"    action send_a {",
			"        output msg_buf msg;",
			"        " + send,
			"        exec body ASM = \"\"\"send={{msg.v}},{{msg.s.x}},{{msg.arr[1]}}\"\"\";",
			"    }",
			"    action display_a {",
			"        input msg_buf msg;",
			"        " + display,
			"        exec body ASM = \"\"\"disp={{msg.v}},{{msg.s.x}},{{msg.arr[1]}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a send;",
			"        display_a disp;",
			"        activity {",
			"            send;",
			"            disp;",
			"            bind send.msg disp.msg;",
			"        }",
			"    }",
			"}",
			"");
		return runSource(src, 1);
	}

	/** Runs src with the seed and the extra arguments. */
	private Result runSource(String src, int seed, String... extra) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, src.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<String>(Arrays.asList("-seed", String.valueOf(seed), in.toString(), "-o",
			out.toString(), "-root", "pss_top::root_a"));
		args.addAll(Arrays.asList(extra));
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String asm = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8) : "";
		return new Result(status, bo.toString("UTF-8"), asm);
	}

	private static void assertContradiction(Result r, String attribute) {
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("[PSS 3.1 Section 13.1.11] ") && r.out.contains(
			"the default constraints of 'send.msg' and 'disp.msg' contradict on '" + attribute
				+ "', so they cannot refer to the same object: 'bindsend.msgdisp.msg;'"),
			r.out);
	}

	@Test
	void theSameValueIsAligned() throws Exception {
		Result r = run("constraint default msg.v == 3;", "constraint default msg.v == 3;");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send=3,5,\\d+\n.*disp=3,5,\\d+\n.*"), r.asm);
	}

	@Test
	void differentValuesContradict() throws Exception {
		assertContradiction(run("constraint default msg.v == 3;", "constraint default msg.v == 4;"), "v");
	}

	@Test
	void aDefaultOnOneSideOnlyHoldsForBoth() throws Exception {
		Result r = run("", "constraint default msg.v == 4;");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send=4,5,\\d+\n.*disp=4,5,\\d+\n.*"), r.asm);
	}

	@Test
	void aDisableOnAnAggregateRemovesTheDefaultsUnderIt() throws Exception {
		// without the disable, x == 6 would contradict the default of the struct type
		Result r = run("constraint default msg.s.x == 6; constraint default disable msg.s;", "");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send=\\d+,5,\\d+\n.*disp=\\d+,5,\\d+\n.*"), r.asm);
	}

	@Test
	void aDefaultOnAnAggregateCannotBeCompared() throws Exception {
		Result r = run("constraint default msg.arr == {0, 1};", "constraint default msg.arr[1] == 1;");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("the default constraints of 'send.msg' and 'disp.msg' cannot be compared on 'arr': "
			+ "'default msg.arr == { 0, 1 }' ("), r.out);
		assertTrue(r.out.contains("test.pss:14:19) of 'send.msg' gives no value to compare"
			+ " (its attribute is an aggregate): 'bindsend.msgdisp.msg;'"), r.out);
	}

	@Test
	void aDefaultOnAnArrayElement() throws Exception {
		assertContradiction(run("constraint default msg.arr[1] == 1;", "constraint default msg.arr[1] == 2;"),
			"arr[1]");
		Result r = run("constraint default msg.arr[1] == 2;", "constraint default msg.arr[1] == 2;");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send=\\d+,5,2\n.*disp=\\d+,5,2\n.*"), r.asm);
	}

	@Test
	void aNestedStructAttribute() throws Exception {
		assertContradiction(run("constraint default msg.s.x == 6;", ""), "s.x");
	}

	/** A buffer with a producer type and two consumer types; body is the activity of root_a. */
	private static String pairs(String send, String disp1, String disp2, String handles, String body) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf { rand bit[8] v; }",
			"    action send_a { output msg_buf msg; " + send + " exec body ASM = \"\"\"send={{msg.v}}\"\"\"; }",
			"    action disp1_a { input msg_buf msg; " + disp1 + " exec body ASM = \"\"\"disp1={{msg.v}}\"\"\"; }",
			"    action disp2_a { input msg_buf msg; " + disp2 + " exec body ASM = \"\"\"disp2={{msg.v}}\"\"\"; }",
			"    action root_a {",
			"        " + handles,
			"        activity { " + body + " }",
			"    }",
			"}",
			"");
	}

	@Test
	void aPairWithoutTheProducerIsCompared() throws Exception {
		// the pair of the two traversals of d1 contradicts, whatever the producer gives
		Result r = runSource(pairs("", "", "", "send_a send; disp1_a d1;",
			"send; d1 with { default msg.v == 3; }; d1 with { default msg.v == 4; }; bind send.msg d1.msg;"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("the default constraints of 'd1.msg' and 'd1.msg' of another traversal of 'd1'"
			+ " contradict on 'v', so they cannot refer to the same object"), r.out);
	}

	@Test
	void aWithBlockBehindTheBindIsCompared() throws Exception {
		Result r = runSource(pairs("", "constraint default msg.v == 7;", "",
			"send_a send; disp1_a d1;", "bind send.msg d1.msg; send with { default msg.v == 5; };"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("test.pss:8:19: the default constraints of 'send.msg' and 'd1.msg' contradict"
			+ " on 'v', so they cannot refer to the same object: 'bindsend.msgd1.msg;'"), r.out);
	}

	@Test
	void aWithBlockBehindTheBindDisablesOrOverridesTheContradictingDefault() throws Exception {
		for (String with : new String[] { "default disable msg.v;", "default msg.v == 3;" }) {
			for (String body : new String[] { "bind send.msg d1.msg; send; d1 with { " + with + " };",
				"send; bind send.msg d1.msg; d1 with { " + with + " };",
				"repeat (1) { if (b == 1) { bind send.msg d1.msg; } } send; d1 with { " + with + " };" }) {
				Result r = runSource(pairs("constraint default msg.v == 3;", "constraint default msg.v == 7;", "",
					"rand bit[1] b; constraint b == 1; send_a send; disp1_a d1;", body), 1);
				assertEquals(0, r.status, body + "\n" + r.out);
				assertEquals("send=3\ndisp1=3\n", r.asm, body);
			}
		}
	}

	@Test
	void aBindInANestedActivityIsComparedWithTheWithBlocksBehindIt() throws Exception {
		Result r = runSource(pairs("constraint default msg.v == 3;", "constraint default msg.v == 7;", "",
			"rand bit[1] b; constraint b == 1; send_a send; disp1_a d1;",
			"repeat (1) { if (b == 1) { bind send.msg d1.msg; } } send; d1 with { default msg.v == 4; };"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("test.pss:8:46: the default constraints of 'send.msg' and 'd1.msg' contradict"
			+ " on 'v', so they cannot refer to the same object: 'bindsend.msgd1.msg;'"), r.out);
	}

	/** An inferred producer of tok_buf whose own activity binds send_a to disp1_a. */
	private static String inferredPair(String with) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf { rand bit[8] v; }",
			"    buffer tok_buf { rand bit[8] t; }",
			"    action send_a { output msg_buf msg; constraint default msg.v == 3;",
			"        exec body ASM = \"\"\"send={{msg.v}}\"\"\"; }",
			"    action disp1_a { input msg_buf msg; constraint default msg.v == 7;",
			"        exec body ASM = \"\"\"disp1={{msg.v}}\"\"\"; }",
			"    action pair_a {",
			"        output tok_buf tok;",
			"        send_a s;",
			"        disp1_a d;",
			"        activity { bind s.msg d.msg; s; d with { " + with + " }; }",
			"    }",
			"    action use_a { input tok_buf tok; exec body ASM = \"\"\"use\"\"\"; }",
			"    action root_a { activity { do use_a; } }",
			"}",
			"");
	}

	@Test
	void aBindInTheActivityOfAnInferredActionIsComparedWithTheWithBlocksBehindIt() throws Exception {
		Result r = runSource(inferredPair("default disable msg.v;"), 1);
		assertEquals(0, r.status, r.out);
		assertEquals("send=3\ndisp1=3\nuse\n", r.asm, r.out);
		r = runSource(inferredPair("default msg.v == 4;"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("test.pss:12:19: the default constraints of 's.msg' and 'd.msg' contradict"
			+ " on 'v', so they cannot refer to the same object: 'binds.msgd.msg;'"), r.out);
	}

	@Test
	void aSolveInsideTheActivityIsComparedAtTheBind() throws Exception {
		// reading send.msg.v solves the traversals recorded in front of it: d1 and send
		// are compared before that solve, the with block behind it when the activity is
		// complete
		for (String body : new String[] {
			"bind send.msg d1.msg; d1 with { default msg.v == 4; }; send; if (send.msg.v > 0) { }",
			"bind send.msg d1.msg; send; if (send.msg.v > 0) { } d1 with { default msg.v == 4; };" }) {
			Result r = runSource(pairs("constraint default msg.v == 3;", "", "", "send_a send; disp1_a d1;", body), 1);
			assertEquals(1, r.status, body + "\n" + r.out);
			assertTrue(r.out.contains("test.pss:8:19: the default constraints of 'send.msg' and 'd1.msg' contradict"
				+ " on 'v', so they cannot refer to the same object: 'bindsend.msgd1.msg;'"), body + "\n" + r.out);
		}
	}

	@Test
	void aLaterTraversalIsComparedWithTheBind() throws Exception {
		// the first traversal disables the default of the type; the second has it, and its
		// reference to the object of the bind is compared when the activity is complete,
		// although send is not traversed
		Result r = runSource(pairs("constraint default msg.v == 3;", "constraint default msg.v == 7;", "",
			"send_a send; disp1_a d1;", "d1 with { default disable msg.v; }; bind send.msg d1.msg; d1;"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("the default constraints of 'send.msg' and 'd1.msg' of another traversal of 'd1'"
			+ " contradict on 'v'"), r.out);
	}

	@Test
	void referencesWithoutDefaultsAgree() throws Exception {
		Result r = runSource(pairs("", "", "", "send_a send; disp1_a d1;",
			"bind send.msg d1.msg; send; repeat (50) { d1; }"), 1);
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("send=(\\d+)\n(disp1=\\1\n){50}"), r.asm);
	}

	/** Inference of the producer of display_a among send_arr_a, send_v_a and send_w_a. */
	private static String inference(String send_w) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"        rand bit[8] w;",
			"        rand array<bit[8], 2> arr;",
			"    }",
			"    action send_arr_a { output msg_buf msg; constraint default msg.arr == {1, 2};",
			"        exec body ASM = \"\"\"send_arr\"\"\"; }",
			"    action send_v_a { output msg_buf msg; constraint default msg.v == 2;",
			"        exec body ASM = \"\"\"send_v\"\"\"; }",
			"    action send_w_a { output msg_buf msg; " + send_w,
			"        exec body ASM = \"\"\"send_w\"\"\"; }",
			"    action display_a {",
			"        input msg_buf msg;",
			"        constraint default msg.v == 7;",
			"        constraint default msg.arr[0] == 1;",
			"        exec body ASM = \"\"\"disp\"\"\";",
			"    }",
			"    action root_a { activity { do display_a; } }",
			"}",
			"");
	}

	@Test
	void aCandidateThatCannotBeComparedIsLeftOut() throws Exception {
		for (int seed = 1; seed <= 8; seed++) {
			Result r = runSource(inference(""), seed, "-info");
			assertEquals(0, r.status, r.out);
			assertEquals("send_w\ndisp\n", r.asm, r.out);
			assertTrue(r.out.contains("Infer action: 'send_arr_a' is left out for 'pss_top.root_a.display_a.msg':"
				+ " the default constraints of 'pss_top.root_a.display_a.msg' and 'send_arr_a' cannot be compared"
				+ " on 'arr'"), r.out);
			assertTrue(r.out.contains("Infer action: 'send_v_a' is left out for 'pss_top.root_a.display_a.msg':"
				+ " the default constraints of 'pss_top.root_a.display_a.msg' and 'send_v_a' contradict on 'v'"),
				r.out);
		}
	}

	@Test
	void noCandidateLeftNamesTheReasonOfEach() throws Exception {
		Result r = runSource(inference("constraint default msg.v == 3;"), 1);
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("cannot infer an action for 'pss_top.root_a.display_a.msg' of type 'msg_buf':"
			+ " the default constraints of every candidate contradict those of the reference or cannot be compared"
			+ " with them: 'send_arr_a' cannot be compared on 'arr', 'send_v_a' contradicts on 'v',"
			+ " 'send_w_a' contradicts on 'v'"), r.out);
	}

	@Test
	void twoReferencesWithOneAggregateDefaultCannotBeCompared() throws Exception {
		// the same default through both references: its value is still not compared
		Result r = run("constraint default msg.arr == {0, 1};", "constraint default msg.arr == {0, 1};");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("the default constraints of 'send.msg' and 'disp.msg' cannot be compared on 'arr': "
			+ "'default msg.arr == { 0, 1 }' ("), r.out);
	}

	@Test
	void aValueThatIsNotAConstantExpressionCannotBeCompared() throws Exception {
		Result r = run("bit[8] g = 3; constraint default msg.v == g;", "constraint default msg.v == 3;");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("the default constraints of 'send.msg' and 'disp.msg' cannot be compared on 'v': "
			+ "'default msg.v == g' ("), r.out);
		assertTrue(r.out.contains("of 'send.msg' gives no value to compare (its value cannot be evaluated as a constant"
			+ " expression before the solve (g is not defined.)): 'bindsend.msgdisp.msg;'"), r.out);
	}

	@Test
	void aValueThatCannotBeEvaluatedIsComparedOnItsOwnAttributeOnly() throws Exception {
		// the other side has no default on v, so nothing is open between the two; the
		// solve of the producer, after its traversal has set g, gives v the value of g
		Result r = run("bit[8] g = 3; constraint default msg.v == g;", "constraint default msg.arr[1] == 1;");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send=3,5,1\n.*disp=3,5,1\n.*"), r.asm);
	}

	@Test
	void aValueThatCannotBeEvaluatedDoesNotLeaveOutACandidateForOtherAttributes() throws Exception {
		String src = String.join("\n",
			"component pss_top {",
			"    buffer msg_buf { rand bit[8] x; rand bit[8] y; }",
			"    action send_g { output msg_buf msg; bit[8] g = 3;",
			"        constraint default msg.x == g;",
			"        exec body ASM = \"\"\"send_g={{msg.x}},{{msg.y}}\"\"\"; }",
			"    action send_p { output msg_buf msg;",
			"        exec body ASM = \"\"\"send_p={{msg.x}},{{msg.y}}\"\"\"; }",
			"    action display_a { input msg_buf msg;",
			"        constraint default msg.y == 5;",
			"        exec body ASM = \"\"\"disp={{msg.x}},{{msg.y}}\"\"\"; }",
			// a default on y of its own for each display_a, which the output of an earlier
			// one does not hold: a producer is inferred for each
			"    action root_a { activity {",
			"        do display_a with { default msg.y == 0; }; do display_a with { default msg.y == 1; };",
			"        do display_a with { default msg.y == 2; }; do display_a with { default msg.y == 3; };",
			"        do display_a with { default msg.y == 4; }; do display_a with { default msg.y == 5; }; } }",
			"}",
			"");
		Result r = runSource(src, 1, "-info");
		assertEquals(0, r.status, r.out);
		// an inferred send_g gives x the value of g, and each display_a reads the values of
		// the producer inferred for it, with the y of its own default
		assertTrue(r.asm.matches("(?s)(.*\n)?send_g=3,(\\d)\ndisp=3,\\2\n.*"), r.asm);
		assertTrue(r.asm.matches("(?s)(.*\n)?(send_[gp]=\\d+,0\ndisp=\\d+,0\n)(send_[gp]=\\d+,1\ndisp=\\d+,1\n)"
			+ "(send_[gp]=\\d+,2\ndisp=\\d+,2\n)(send_[gp]=\\d+,3\ndisp=\\d+,3\n)"
			+ "(send_[gp]=\\d+,4\ndisp=\\d+,4\n)(send_[gp]=\\d+,5\ndisp=\\d+,5\n).*"), r.asm);
		assertFalse(r.out.contains("is left out"), r.out);
		assertFalse(r.out.contains("Reuse output:"), r.out);
	}

	@Test
	void theCauseOfAFailedEvaluation() {
		assertEquals("BigInteger would overflow supported range",
			PSSFlowDefaults.cause(new ArithmeticException("BigInteger would overflow supported range")));
		assertEquals("ArithmeticException", PSSFlowDefaults.cause(new ArithmeticException()));
		assertEquals("it reads an instance that does not exist when the references are compared",
			PSSFlowDefaults.cause(new NullPointerException("Cannot invoke \"x\" because \"y\" is null")));
		assertEquals("g is not defined.",
			PSSFlowDefaults.cause(PSSException.error("PSSMemberPathElemExpression", "g is not defined.", 0)));
	}

	/**
	 * The solver of the traversal of handle in src, with the constraints of the whole
	 * scenario collected, after the evaluation of the activity of root_a.
	 */
	private PSSSolver solverOf(String src, String handle) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, src.getBytes(StandardCharsets.UTF_8));
		PSSRun run = new PSSRun(new PrintStream(new ByteArrayOutputStream(), true, "UTF-8"));
		run.random().initRandom(1);
		ArrayList<String> files = new ArrayList<String>(Arrays.asList(in.toString()));
		PSSModel model = PSSGenMain.createModel(run, PSSGenMain.parseFiles(run, files));
		PSSActionInst root = PSSGenMain.traverseRootAction(run, model, "pss_top::root_a");
		PSSActionInst inst = null;
		for (PSSInst child : root.getInsts()) {
			if (child.getId().equals(handle))
				inst = (PSSActionInst) child;
		}
		PSSSolver solver = ((PSSActionModel) inst.getTypeDecl()).createSolver(inst);
		inst.collectConstraint(solver);
		return solver;
	}

	/** A producer and n traversals of one consumer handle, bound; disp holds the consumer's constraints. */
	private static String many(String disp, int n) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf { rand bit[8] v; constraint default v == 1; }",
			"    action send_a { output msg_buf msg; exec body ASM = \"\"\"send={{msg.v}}\"\"\"; }",
			"    action disp_a { input msg_buf msg; " + disp + " exec body ASM = \"\"\"disp={{msg.v}}\"\"\"; }",
			"    action root_a {",
			"        send_a send; disp_a disp;",
			"        activity { bind send.msg disp.msg; send; repeat (" + n + ") { disp; } }",
			"    }",
			"}",
			"");
	}

	@Test
	void theReferencesWithTheSameDefaultsShareOneGroup() throws Exception {
		for (int n : new int[] { 1, 4, 40 }) {
			// the solved action's own, that of its reference, and one for all the others
			assertEquals(3, solverOf(many("", n), "send").groupCount(), "n = " + n);
			assertEquals(3, solverOf(many("constraint default msg.v == 1;", n), "send").groupCount(), "n = " + n);
			// a default under an if constraint is not shared
			assertEquals(2 + n, solverOf(many("constraint if (1 == 1) { default msg.v == 1; }", n), "send")
				.groupCount(), "n = " + n);
		}
	}

	@Test
	void aSharedGroupNamesEachReference() throws Exception {
		String src = String.join("\n",
			"component pss_top {",
			"    buffer msg_buf { rand bit[8] v; }",
			"    action send_a { output msg_buf msg; constraint msg.v == 7; exec body ASM = \"\"\"send={{msg.v}}\"\"\"; }",
			"    action disp_a { input msg_buf msg; constraint default msg.v == 5; exec body ASM = \"\"\"disp={{msg.v}}\"\"\"; }",
			"    action root_a {",
			"        send_a send; disp_a disp;",
			"        activity { bind send.msg disp.msg; send; repeat (3) { disp; } }",
			"    }",
			"}",
			"");
		// the solve of send has one group for the three references of disp; with a regular
		// constraint that agrees, the scenario is solved
		assertEquals(3, solverOf(src.replace("constraint msg.v == 7;", "constraint msg.v == 5;"), "send").groupCount());
		Result r = runSource(src, 1);
		assertEquals(1, r.status, r.out);
		// one item for each of the three references, as for references with groups of their own
		String item = "'default msg\\.v == 5' \\(\\S*test\\.pss:4:50\\) through 'pss_top\\.root_a\\.disp\\.msg'";
		assertTrue(Pattern.compile("\\[OVERCONSTRAINT\\] 'pss_top\\.root_a\\.send\\.msg\\.v' is over-constrained; the default"
			+ " constraints on it: " + item + ", " + item + ", " + item + "\n").matcher(r.out).find(), r.out);
	}
}
