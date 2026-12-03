package pssgen.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * PSS 3.1 Section 13.4.3: the constraints of the actions that input a buffer object
 * in the solves of the actions that input it after them, the check of the values of the
 * object when the scenario is complete (PSSFlowConsumers), and the constraints that
 * these leave out.
 */
class FlowConsumersTest {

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

	private Result run(String hi, String lo, String root, String hiWith, String loWith) throws Exception {
		return run("", "", hi, lo, root, hiWith, loWith);
	}

	/**
	 * Runs a producer whose object is bound to two consumers, hi solved before lo, with the
	 * text in front of the component, the members added to the component, to hi and to
	 * root_a, the constraint of lo, and the with blocks of the traversals of hi and lo.
	 */
	private Result run(String pre, String comp, String hi, String lo, String root, String hiWith, String loWith)
			throws Exception {
		String src = String.join("\n",
			pre,
			"component pss_top {",
			"    " + comp,
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action hi_a {",
			"        input msg_buf i;",
			"        " + hi,
			"        exec body ASM = \"\"\"hi {{i.v}}\"\"\";",
			"    }",
			"    action lo_a {",
			"        input msg_buf i;",
			"        constraint " + lo + ";",
			"        exec body ASM = \"\"\"lo {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        " + root,
			"        send_a p;",
			"        hi_a hi;",
			"        lo_a lo;",
			"        activity {",
			"            p;",
			"            hi" + hiWith + ";",
			"            lo" + loWith + ";",
			"            bind p.o {hi.i, lo.i};",
			"        }",
			"    }",
			"}",
			"");
		return runSource(src);
	}

	/** Runs src with seed 1 and root pss_top::root_a. */
	private Result runSource(String src) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, src.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		String[] args = { "-seed", "1", in.toString(), "-o", out.toString(), "-root", "pss_top::root_a" };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		String asm = Files.exists(out) ? new String(Files.readAllBytes(out), StandardCharsets.UTF_8) : "";
		return new Result(status, bo.toString("UTF-8"), asm);
	}

	/** the detail of a failed solve of action that names the constraints solved before */
	private static String applied(String action, String constraints) {
		return "; the solve of 'pss_top.root_a." + action + "' also applies these constraints of the actions solved"
			+ " before on its flow objects (PSS 3.1 Section 13.4.3): " + constraints;
	}

	/** the detail of a failed solve of lo that names the constraint text of hi */
	private static String applied(String text) {
		return applied("lo", "'" + text + "' of 'pss_top.root_a.hi'");
	}

	@Test
	void aFalseConstraintOfAnEarlierInputStopsTheRun() throws Exception {
		Result r = run("constraint i.v > 200;", "i.v < 50", "", "", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("[OVERCONSTRAINT] 'pss_top.root_a.p.o.v' is over-constrained" + applied("i.v>200")),
			r.out);
	}

	@Test
	void aConstraintThatCannotBeEvaluatedStopsTheRun() throws Exception {
		Result r = run("constraint 100 / i.v < 50;", "i.v == 0", "", "", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("division by zero: 100 / 0" + applied("100/i.v<50")), r.out);
	}

	@Test
	void theConstraintRepeatedInTheWithBlockOfTheLastInputHolds() throws Exception {
		Result r = run("constraint i.v > 100;", "i.v < 120", "", "", " with { i.v > 100; }");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*send (1[01]\\d)\n.*hi \\1\n.*lo \\1\n.*"), r.asm);
	}

	@Test
	void aFieldOfTheInputIsReadWithTheValueItsSolveGave() throws Exception {
		Result r = run("bit[8] lim = 200; constraint i.v > lim;", "i.v < 50", "", "", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>lim")), r.out);
	}

	@Test
	void aFieldWrittenByPostSolveIsReadWithTheValueItsSolveGave() throws Exception {
		Result r = run("bit[8] lim = 200; constraint i.v > lim; exec post_solve { lim = 0; }", "i.v < 50", "", "",
			"");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>lim")), r.out);
	}

	@Test
	void aFieldWrittenByPostSolveKeepsItsValueInTheOutput() throws Exception {
		// lim is 20 in the solve of hi and 90 after its post_solve: the check reads 20, on
		// which the constraint holds, and the output prints 90
		Result r = runSource(String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action hi_a {",
			"        input msg_buf i;",
			"        bit[8] lim = 20;",
			"        constraint i.v > lim;",
			"        exec post_solve {",
			"            lim = 90;",
			"        }",
			"        exec body ASM = \"\"\"hi {{i.v}} {{lim}}\"\"\";",
			"    }",
			"    action lo_a {",
			"        input msg_buf i;",
			"        constraint i.v > 30 && i.v < 50;",
			"        exec body ASM = \"\"\"lo {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        hi_a hi;",
			"        lo_a lo;",
			"        activity {",
			"            p;",
			"            hi;",
			"            lo;",
			"            bind p.o {hi.i, lo.i};",
			"        }",
			"    }",
			"}",
			""));
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi (3[1-9]|4[0-9]) 90\n.*"), r.asm);
	}

	@Test
	void aFalseConstraintInTheWithBlockOfAnEarlierInputStopsTheRun() throws Exception {
		Result r = run("", "i.v < 50", "", " with { i.v > 200; }", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>200")), r.out);
	}

	@Test
	void aContradictionInTheWithBlockOfTheLastInputStopsItsSolve() throws Exception {
		Result r = run("constraint i.v > 130;", "i.v < 120", "", "", " with { i.v > 130; }");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("[OVERCONSTRAINT] 'pss_top.root_a.p.o.v' is over-constrained"), r.out);
	}

	@Test
	void aConstraintThatReadsAFieldOfAnotherActionIsNotChecked() throws Exception {
		Result r = run("", "i.v < 50", "rand bit[8] f; constraint f == 200;", " with { i.v >= this.f; }", "");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi ([0-9]|[1-4][0-9])\n.*"), r.asm);
	}

	@Test
	void aDefaultConstraintIsAppliedByTheLaterSolve() throws Exception {
		// the default of hi applies in the solve of lo too, which gives the object the value
		// of the default
		Result r = run("constraint default i.v == 30;", "i.v < 50", "", "", "");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*send 30\n.*hi 30\n.*lo 30\n.*"), r.asm);
	}

	@Test
	void aDefaultConstraintIsNotChecked() throws Exception {
		// the post_solve of lo writes 40 to the object: the same constraint, not as a
		// default, stops the run on it, and as a default of hi it completes
		String lo = "constraint i.v < 50; exec post_solve { i.v = 40; }";
		Result r = objects("", V, "constraint i.v == 30;", "hi {{i.v}}", lo, "lo {{i.v}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("this constraint of 'pss_top.root_a.hi' is false: 'i.v==30'"), r.out);
		r = objects("", V, "constraint default i.v == 30;", "hi {{i.v}}", lo, "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 40\nlo 40\n.*"), r.asm);
	}

	@Test
	void aConstraintUnderIfIsNotChecked() throws Exception {
		Result r = run("constraint if (i.v > 10) { i.v > 200; }", "i.v == 30", "", "", "");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 30\n.*"), r.asm);
	}

	@Test
	void aConstraintThatReadsAStaticConstantIsChecked() throws Exception {
		Result r = run("package cfg_pkg { const bit[8] LIM = 200; }", "", "constraint i.v > cfg_pkg::LIM;", "i.v < 50",
			"", "", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>cfg_pkg::LIM")), r.out);
	}

	@Test
	void aConstraintThatReadsAScalarMemberOfAStructFieldIsChecked() throws Exception {
		Result r = run("", "struct lim_s { rand bit[8] x; }", "rand lim_s s; constraint s.x == 200; constraint i.v > s.x;",
			"i.v < 50", "", "", "");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>s.x")), r.out);
	}

	@Test
	void aConstraintThatReadsAFieldOfTheComponentIsNotChecked() throws Exception {
		Result r = run("", "bit[8] lim = 200;", "constraint i.v > comp.lim;", "i.v < 50", "", "", "");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi ([0-9]|[1-4][0-9])\n.*"), r.asm);
	}

	/** A producer whose object is bound to the inputs of a, b and c, solved in that order. */
	private static String threeInputs(String a, String b, String c) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action a_a {",
			"        input msg_buf i;",
			"        constraint " + a + ";",
			"        exec body ASM = \"\"\"a {{i.v}}\"\"\";",
			"    }",
			"    action b_a {",
			"        input msg_buf i;",
			"        constraint " + b + ";",
			"        exec body ASM = \"\"\"b {{i.v}}\"\"\";",
			"    }",
			"    action c_a {",
			"        input msg_buf i;",
			"        constraint " + c + ";",
			"        exec body ASM = \"\"\"c {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        a_a a;",
			"        b_a b;",
			"        c_a c;",
			"        activity {",
			"            p;",
			"            a;",
			"            b;",
			"            c;",
			"            bind p.o {a.i, b.i, c.i};",
			"        }",
			"    }",
			"}",
			"");
	}

	@Test
	void eachLaterSolveSatisfiesTheEarlierConstraints() throws Exception {
		// the solve of b applies the constraint of a, and the solve of c those of a and b
		Result r = runSource(threeInputs("i.v > 100", "i.v < 200", "i.v > 100 && i.v < 200"));
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*send (1\\d\\d)\n.*a \\1\n.*b \\1\n.*c \\1\n.*"), r.asm);
	}

	@Test
	void theFailedSolveNamesTheConstraintsOfTheActionsBeforeIt() throws Exception {
		Result r = runSource(threeInputs("i.v > 100", "i.v < 200", "i.v < 50"));
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("c", "'i.v>100' of 'pss_top.root_a.a', 'i.v<200' of 'pss_top.root_a.b'")),
			r.out);
	}

	@Test
	void aValueWrittenByThePostSolveOfTheLastSolveIsChecked() throws Exception {
		// b has no constraint, and its post_solve writes the value the output prints, on
		// which the constraint of a is false; the message names b, whose solve is the last
		Result r = runSource(String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action a_a {",
			"        input msg_buf i;",
			"        constraint i.v > 100;",
			"        exec body ASM = \"\"\"a {{i.v}}\"\"\";",
			"    }",
			"    action b_a {",
			"        input msg_buf i;",
			"        exec post_solve { i.v = 5; }",
			"        exec body ASM = \"\"\"b {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        a_a a;",
			"        b_a b;",
			"        activity {",
			"            p;",
			"            a;",
			"            b;",
			"            bind p.o {a.i, b.i};",
			"        }",
			"    }",
			"}",
			""));
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("[UNSUPPORTED] ") && r.out.contains("after the solve of 'pss_top.root_a.b' the flow"
			+ " object of 'pss_top.root_a.a.i' has values on which this constraint of 'pss_top.root_a.a' is false:"
			+ " 'i.v>100'"), r.out);
	}

	/**
	 * A producer p of an object with the attributes v and w, bound to the input of the
	 * consumer c, with the members of each action and the statements of the activity.
	 */
	private static String producer(String prod, String cons, String activity) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"        rand bit[8] w;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        " + prod,
			"    }",
			"    action get_a {",
			"        input msg_buf i;",
			"        " + cons,
			"        exec body ASM = \"\"\"get {{i.v}} {{i.w}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        get_a c;",
			"        activity {",
			"            " + activity,
			"            bind p.o c.i;",
			"        }",
			"    }",
			"}",
			"");
	}

	private static final String SEND = "exec body ASM = \"\"\"send {{o.v}} {{o.w}}\"\"\";";

	@Test
	void aConstraintOfTheProducerHoldsAfterTheSolveOfAConsumer() throws Exception {
		Result r = runSource(producer("constraint o.v == 3; " + SEND, "constraint i.w == 4;", "p; c;"));
		assertEquals(0, r.status, r.out);
		assertEquals("send 3 4\nget 3 4\n", r.asm.replace("\r", ""), r.out);
	}

	@Test
	void aConstraintOfTheProducerOnAFieldOfItsOwnHoldsAfterTheSolveOfAConsumer() throws Exception {
		String prod = "rand bit[8] x; constraint x > 100; constraint o.v == x;"
			+ " exec body ASM = \"\"\"send {{o.v}} {{x}}\"\"\";";
		Result r = runSource(producer(prod, "constraint i.w == 4;", "p; c;"));
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)send (\\d+) \\1\nget \\1 4\n.*"), r.asm);
	}

	@Test
	void aConstraintInTheWithBlockOfTheProducerHoldsAfterTheSolveOfAConsumer() throws Exception {
		Result r = runSource(producer(SEND, "constraint i.w == 4;", "p with { o.v == 3; }; c;"));
		assertEquals(0, r.status, r.out);
		assertEquals("send 3 4\nget 3 4\n", r.asm.replace("\r", ""), r.out);
	}

	@Test
	void aConsumerThatContradictsTheProducerStopsItsSolve() throws Exception {
		Result r = runSource(producer("constraint o.v > 100; " + SEND, "constraint i.v < 50;", "p; c;"));
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("[OVERCONSTRAINT] 'pss_top.root_a.p.o.v' is over-constrained"
			+ applied("c", "'o.v>100' of 'pss_top.root_a.p'")), r.out);
	}

	@Test
	void theTraversalsOfTheProducerAndTheConsumerInALoopAgree() throws Exception {
		String prod = "rand bit[8] x; constraint x > 100; constraint o.v == x; " + SEND;
		Result r = runSource(producer(prod, "rand bit[8] y; constraint y < 5; constraint i.w == y;",
			"repeat (3) { p; c; }"));
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s)(send (\\d+) (\\d)\nget \\2 \\3\n)\\1\\1.*"), r.asm);
	}

	@Test
	void aConstraintOfTheProducerIsNotCheckedOnAValueItsPostSolveWrites() throws Exception {
		Result r = runSource(producer("constraint o.v > 100; exec post_solve { o.w = o.v; o.v = 5; } " + SEND,
			"exec body ASM = \"\"\"only {{i.v}}\"\"\";", "p;"));
		assertEquals(0, r.status, r.out);
		Matcher m = Pattern.compile("(?s)send 5 (\\d+)\n.*").matcher(r.asm);
		assertTrue(m.matches(), r.asm);
		assertTrue(Integer.parseInt(m.group(1)) > 100, r.asm);
	}

	/** A producer whose object is bound to the input of hi, traversed twice, and of lo. */
	private static String twoTraversals(String lo) {
		return String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action hi_a {",
			"        input msg_buf i;",
			"        rand bit[8] k;",
			"        constraint k < 40;",
			"        constraint i.v > k;",
			"        exec body ASM = \"\"\"hi {{i.v}} {{k}}\"\"\";",
			"    }",
			"    action lo_a {",
			"        input msg_buf i;",
			"        constraint " + lo + ";",
			"        exec body ASM = \"\"\"lo {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        hi_a hi;",
			"        lo_a lo;",
			"        activity {",
			"            p;",
			"            repeat (2) {",
			"                hi;",
			"            }",
			"            lo;",
			"            bind p.o {hi.i, lo.i};",
			"        }",
			"    }",
			"}",
			"");
	}

	@Test
	void eachTraversalOfAHandleIsKeptWithTheValuesOfItsOwnSolve() throws Exception {
		Result r = runSource(twoTraversals("i.v == 45"));
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 45 ([0-9]|[1-3][0-9])\n.*hi 45 ([0-9]|[1-3][0-9])\n.*lo 45\n.*"), r.asm);
		r = runSource(twoTraversals("i.v == 0"));
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v>k")), r.out);
	}

	@Test
	void aSolveTakenBackForAnotherOutputLeavesNoConstraint() throws Exception {
		// hi reads the output of p first; with its value, below 201 on seed 1, the solve of
		// hi finds no solution, so it is taken back and an action is inferred for the input;
		// only the solve that completes keeps the constraint of hi, which holds on the
		// object of the inferred action
		Result r = runSource(String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action hi_a {",
			"        input msg_buf i;",
			"        rand bit[8] k;",
			"        constraint k == 201;",
			"        constraint i.v >= k;",
			"        exec body ASM = \"\"\"hi {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        hi_a hi;",
			"        activity {",
			"            p;",
			"            hi;",
			"        }",
			"    }",
			"}",
			""));
		assertEquals(0, r.status, r.out);
		// two sends: the output of p, below 201, then that of the inferred action, which hi reads
		assertTrue(r.asm.matches("(?s)send ([0-9]|[1-9][0-9]|1[0-9][0-9]|200)\nsend (2[0-9][0-9])\nhi \\2\n.*"), r.asm);
	}

	/**
	 * Runs a producer whose object, of a buffer type with the members buf, is bound to the
	 * inputs of hi and of lo, solved in that order, with the members comp in the component
	 * and the members and the exec body template of each consumer.
	 */
	private Result objects(String comp, String buf, String hi, String hiBody, String lo, String loBody)
			throws Exception {
		return runSource(String.join("\n",
			"component pss_top {",
			"    " + comp,
			"    buffer msg_buf {",
			"        " + buf,
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send\"\"\";",
			"    }",
			"    action hi_a {",
			"        input msg_buf i;",
			"        " + hi,
			"        exec body ASM = \"\"\"" + hiBody + "\"\"\";",
			"    }",
			"    action lo_a {",
			"        input msg_buf i;",
			"        " + lo,
			"        exec body ASM = \"\"\"" + loBody + "\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        hi_a hi;",
			"        lo_a lo;",
			"        activity {",
			"            p;",
			"            hi;",
			"            lo;",
			"            bind p.o {hi.i, lo.i};",
			"        }",
			"    }",
			"}",
			""));
	}

	private static final String V = "rand bit[8] v;";

	@Test
	void aBitSelectOfAFieldIsReadWithTheWholeValueOfTheField() throws Exception {
		Result r = objects("", V, "bit[8] lim = 2; constraint i.v == lim[1];", "hi {{i.v}} {{lim}}",
			"constraint i.v == 1;", "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 1 2\nlo 1\n.*"), r.asm);
		r = objects("", V, "bit[8] lim = 2; constraint i.v == lim[1];", "hi {{i.v}} {{lim}}",
			"constraint i.v == 0;", "lo {{i.v}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v==lim[1]")), r.out);
	}

	@Test
	void aPartSelectOfAFieldIsReadWithTheWholeValueOfTheField() throws Exception {
		Result r = objects("", V, "bit[8] lim = 6; constraint i.v == lim[3:1];", "hi {{i.v}} {{lim}}",
			"constraint i.v == 3;", "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 3 6\nlo 3\n.*"), r.asm);
		r = objects("", V, "bit[8] lim = 6; constraint i.v == lim[3:1];", "hi {{i.v}} {{lim}}",
			"constraint i.v == 5;", "lo {{i.v}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v==lim[3:1]")), r.out);
	}

	@Test
	void aBitSelectOfAnAttributeLeavesTheWholeValueToTheLaterSolveAndTheOutput() throws Exception {
		Result r = objects("", V, "constraint i.v[0] == 1;", "hi {{i.v}}", "constraint i.v == 201;", "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 201\nlo 201\n.*"), r.asm);
		r = objects("", V, "constraint i.v[0] == 1;", "hi {{i.v}}", "constraint i.v == 200;", "lo {{i.v}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v[0]==1")), r.out);
	}

	@Test
	void anIndexIntoAFieldIsReadWithTheValueItsSolveGave() throws Exception {
		// the post_solve of hi moves k to the element 9, on which the constraint of hi is
		// false; its solve gave k the element 7, the value of the object
		String hi = "rand bit[2] k; rand array<bit[8],4> tab; constraint k == 0; constraint tab[0] == 7;"
			+ " constraint tab[1] == 9; constraint i.v == tab[k]; exec post_solve { k = 1; }";
		Result r = objects("", V, hi, "hi {{i.v}} {{k}}", "constraint i.v == 7;", "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi 7 1\nlo 7\n.*"), r.asm);
		r = objects("", V, hi, "hi {{i.v}} {{k}}", "constraint i.v == 9;", "lo {{i.v}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.v==tab[k]")), r.out);
	}

	@Test
	void anIndexIntoAnAttributeIsReadWithTheValueItsSolveGave() throws Exception {
		String hi = "rand bit[1] k; constraint k == 0; constraint i.a[k] > 5; exec post_solve { k = 1; }";
		Result r = objects("", "rand array<bit[8],2> a;", hi, "hi {{k}}",
			"constraint i.a[0] == 7; constraint i.a[1] == 0;", "lo");
		assertEquals(0, r.status, r.out);
		r = objects("", "rand array<bit[8],2> a;", hi, "hi {{k}}",
			"constraint i.a[0] == 0; constraint i.a[1] == 7;", "lo");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.a[k]>5")), r.out);
	}

	@Test
	void aConstraintThroughTwoInputsOfOneObjectIsKept() throws Exception {
		Result r = runSource(String.join("\n",
			"component pss_top {",
			"    buffer msg_buf {",
			"        rand bit[8] v;",
			"    }",
			"    action send_a {",
			"        output msg_buf o;",
			"        exec body ASM = \"\"\"send {{o.v}}\"\"\";",
			"    }",
			"    action two_a {",
			"        input msg_buf a;",
			"        input msg_buf b;",
			"        constraint a.v + b.v > 300;",
			"        exec body ASM = \"\"\"two {{a.v}}\"\"\";",
			"    }",
			"    action lo_a {",
			"        input msg_buf i;",
			"        constraint i.v < 50;",
			"        exec body ASM = \"\"\"lo {{i.v}}\"\"\";",
			"    }",
			"    action root_a {",
			"        send_a p;",
			"        two_a t;",
			"        lo_a lo;",
			"        activity {",
			"            p;",
			"            t;",
			"            lo;",
			"            bind p.o {t.a, t.b, lo.i};",
			"        }",
			"    }",
			"}",
			""));
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("lo", "'a.v+b.v>300' of 'pss_top.root_a.t'")), r.out);
	}

	/**
	 * The forms the check leaves out, each false on the values of the object at the end:
	 * the run completes, as without the check.
	 */
	private void notChecked(String comp, String buf, String hi, String lo) throws Exception {
		Result r = objects(comp, buf, hi, "hi", lo, "lo");
		assertEquals(0, r.status, r.out);
		assertFalse(r.out.contains("[UNSUPPORTED]"), r.out);
	}

	@Test
	void anElementOfAListFieldIsNotChecked() throws Exception {
		notChecked("", V, "list<bit[8]> l; exec pre_solve { l.push_back(200); } constraint i.v > l[0];",
			"constraint i.v < 50;");
	}

	@Test
	void aForeachConstraintIsNotChecked() throws Exception {
		notChecked("", "rand array<bit[8],2> a;", "constraint foreach (i.a[j]) { i.a[j] > 200; }",
			"constraint i.a[0] < 50;");
	}

	@Test
	void aConstraintThatCallsAFunctionIsNotChecked() throws Exception {
		notChecked("pure function bit[8] lim() { return 200; }", V, "constraint i.v > comp.lim();",
			"constraint i.v < 50;");
	}

	@Test
	void anIndexIntoAMapAttributeIsNotChecked() throws Exception {
		notChecked("", "rand bit[8] v; map<bit[8], bit[8]> m = {1: 200};", "constraint i.v > i.m[1];",
			"constraint i.v < 50;");
	}

	@Test
	void anIndexIntoAMapFieldIsNotChecked() throws Exception {
		// the constraint of hi is false on the value lo gives the object, and the run prints
		// what it prints without the check; mm keeps its one key, as a read adds none
		String hi = "map<bit[8], bit[8]> mm = {1: 200}; rand bit[8] k; constraint k == 1;"
			+ " constraint i.v > mm[k];";
		Result r = objects("", V, hi, "hi {{i.v}} {{mm.size()}}", "constraint i.v < 50;", "lo {{i.v}}");
		assertEquals(0, r.status, r.out);
		Matcher m = Pattern.compile("(?s).*hi (\\d+) 1\nlo \\1\n.*").matcher(r.asm);
		assertTrue(m.matches(), r.asm);
		assertTrue(Integer.parseInt(m.group(1)) < 50, r.asm);
	}

	@Test
	void anEnumAttributeIsChecked() throws Exception {
		String comp = "enum color_e { RED, GREEN, BLUE };";
		Result r = objects(comp, "rand color_e c;", "constraint i.c == RED;", "hi {{i.c}}", "constraint i.c == RED;",
			"lo {{i.c}}");
		assertEquals(0, r.status, r.out);
		// a template prints the name of an enum item
		assertTrue(r.asm.matches("(?s).*hi RED\nlo RED\n.*"), r.asm);
		r = objects(comp, "rand color_e c;", "constraint i.c == RED;", "hi {{i.c}}", "constraint i.c != RED;",
			"lo {{i.c}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.c==RED")), r.out);
	}

	@Test
	void aBoolAttributeIsChecked() throws Exception {
		Result r = objects("", "rand bool b;", "constraint i.b == true;", "hi {{i.b}}", "constraint i.b == true;",
			"lo {{i.b}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi true\nlo true\n.*"), r.asm);
		r = objects("", "rand bool b;", "constraint i.b == true;", "hi {{i.b}}", "constraint i.b == false;",
			"lo {{i.b}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains(applied("i.b==true")), r.out);
	}

	@Test
	void aStringAttributeIsChecked() throws Exception {
		String buf = "rand bit[8] v; string s = \"x\";";
		Result r = objects("", buf, "constraint i.s == \"x\";", "hi {{i.s}}", "constraint i.v < 50;", "lo {{i.s}}");
		assertEquals(0, r.status, r.out);
		assertTrue(r.asm.matches("(?s).*hi x\nlo x\n.*"), r.asm);
		r = objects("", buf, "constraint i.s == \"x\";", "hi {{i.s}}",
			"constraint i.v < 50; exec post_solve { i.s = \"y\"; }", "lo {{i.s}}");
		assertEquals(1, r.status, r.out);
		assertTrue(r.out.contains("this constraint of 'pss_top.root_a.hi' is false: 'i.s==x'"), r.out);
	}
}
