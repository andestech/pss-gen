package pssgen.model;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;
import pssgen.expr.PSSExprType;
import pssgen.expr.PSSExpression;
import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSInst;
import pssgen.util.PSSException;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A call that uses a default parameter value evaluates the default once, also when the
 * default is checked against that of another declaration of the function (PSS 3.1 Section
 * 20.2.4 c)), and the formal gets the value that was checked.
 */
class DefaultValueOnceTest {

	@TempDir
	Path tmp;

	/** A default value of 3 that counts its evaluations. */
	private static final class Counting extends PSSExpression {
		int evaluations;

		@Override
		public PSSExprType selfType(PSSInst scope) {
			return PSSExprType.INT65;
		}

		@Override
		public PSSVal eval(PSSInst var) {
			evaluations++;
			return new PSSIntVal(3);
		}

		@Override
		public PSSVal evalAt(PSSInst scope, PSSExprType p) {
			evaluations++;
			return new PSSIntVal(3);
		}
	}

	/**
	 * The parameter y of h, declared with the default p::Q, 3, and redeclared with the
	 * default other, with the original default replaced by def.
	 */
	private PSSFunctionModel h(int other, Counting def) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, String.join("\n",
			"package p {",
			"    static const int Q = 3;",
			"}",
			"function int h(int y = p::Q);",
			"function int h(int y = " + other + ") {",
			"    return y;",
			"}",
			"component pss_top {",
			"    action root_a {",
			"    }",
			"}",
			"").getBytes(StandardCharsets.UTF_8));
		PrintStream sink =
			new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
		PSSRun run = new PSSRun(sink);
		run.random().initRandom(1);
		ArrayList<String> files = new ArrayList<String>();
		files.add(in.toString());
		PSSModel model = PSSGenMain.createModel(run, PSSGenMain.parseFiles(run, files));
		PSSFunctionModel h = model.findFunction("h");
		PSSFunctionParameter y = h.getPrototype().getParameters().get(0);
		assertFalse(y.getOtherDefaults().isEmpty());
		y.m_default_value = def;
		return h;
	}

	@Test
	void aCheckedDefaultIsEvaluatedOnce() throws Exception {
		Counting def = new Counting();
		PSSFunctionModel h = h(3, def);
		PSSInst res = new PSSFunctionInst(h, new ArrayList<PSSVal>()).eval(null);
		assertEquals(1, def.evaluations);
		assertEquals(3, res.toVal().toInt());
	}

	/** The value of the default, 3, is checked against the other default, 4. */
	@Test
	void aCheckedDefaultIsComparedWithTheOther() throws Exception {
		Counting def = new Counting();
		PSSFunctionModel h = h(4, def);
		PSSException e = assertThrows(PSSException.class,
			() -> new PSSFunctionInst(h, new ArrayList<PSSVal>()).eval(null));
		assertEquals("The default value of parameter 'y' in the redeclaration of function 'h'"
			+ " shall be equal to the original one", e.getMessage());
		assertEquals(1, def.evaluations);
	}
}
