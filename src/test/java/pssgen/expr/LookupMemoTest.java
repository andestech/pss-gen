package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSAttrField;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSModel;
import pssgen.util.PSSRun;

/**
 * One path element read for two owners: the function that a call names and the type of a
 * member are looked up again when the owner changes, so the same element gives the type
 * of each owner in turn, and the function is looked up again when the kind of lookup
 * changes (see m_function_lookup and m_member_lookup of PSSMemberPathElemExpression).
 */
class LookupMemoTest {

	@TempDir
	Path tmp;

	private static final String SOURCE = String.join("\n",
		"struct a_s {",
		"    bit[4] w;",
		"}",
		"struct b_s {",
		"    int[12] w;",
		"}",
		"component c_a {",
		"    function bit[4] f() {",
		"        return 1;",
		"    }",
		"    action act {",
		"        a_s s;",
		"    }",
		"}",
		"component c_b {",
		"    function int[12] f() {",
		"        return 1;",
		"    }",
		"    action act {",
		"        b_s s;",
		"    }",
		"}",
		"component pss_top {",
		"    c_a ca;",
		"    c_b cb;",
		"    action root_a {",
		"    }",
		"}",
		"");

	private PSSModel model;

	/** An action of type type under the component instance comp, with its fields. */
	private PSSActionInst action(PSSComponentInst comp, String type) {
		PSSActionModel m = (PSSActionModel) model.findObject(type);
		PSSActionInst a = m.declInst(true);
		comp.addInst(a);
		a.chooseContext();
		for (PSSAttrField field : m.getAttrfield())
			field.eval(a);
		return a;
	}

	/** Parses SOURCE into model and returns the run. */
	private PSSRun parse() throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, SOURCE.getBytes(StandardCharsets.UTF_8));
		PrintStream sink =
			new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8);
		PSSRun run = new PSSRun(sink);
		run.random().initRandom(1);
		ArrayList<String> files = new ArrayList<String>();
		files.add(in.toString());
		model = PSSGenMain.createModel(run, PSSGenMain.parseFiles(run, files));
		return run;
	}

	@Test
	void anElementReadForTwoOwnersGivesTheTypeOfEach() throws Exception {
		PSSRun run = parse();
		PSSActionModel root = (PSSActionModel) model.findObject("pss_top::root_a");
		PSSComponentModel top_model = root.getComp();
		PSSComponentInst top = top_model.declInst(top_model.getId(), true, run);
		top.init_down();
		top.init_up();
		run.endConstruction();
		PSSInst a = action((PSSComponentInst) top.findInstanceUnder("ca"), "c_a::act");
		PSSInst b = action((PSSComponentInst) top.findInstanceUnder("cb"), "c_b::act");
		PSSExprType a4 = PSSExprType.of(4, false);
		PSSExprType b12 = PSSExprType.of(12, true);

		PSSExpression call = TypedFixture.expr("f()");
		assertEquals(a4, call.selfType(a));
		assertEquals(b12, call.selfType(b));
		assertEquals(a4, call.selfType(a));

		PSSExpression member = TypedFixture.expr("s.w");
		assertEquals(a4, member.selfType(a));
		assertEquals(b12, member.selfType(b));
		assertEquals(a4, member.selfType(a));
	}

	/**
	 * The function that an element names is looked up by findFunction or by
	 * findDeclaration, and the two can differ in one model: in c_a, findFunction passes
	 * over the action act, which findDeclaration finds. A lookup of one kind does not
	 * answer one of the other kind.
	 */
	@Test
	void aFunctionLookupIsKeyedByItsKind() throws Exception {
		parse();
		PSSModel c_a = model.findObject("c_a");
		PSSModel act = c_a.findDeclaration("act");
		assertNotNull(act);
		PSSMemberPathElemExpression e = new PSSMemberPathElemExpression("act",
			new ArrayList<PSSExpression>(), null, PSSScope.Context.EXEC_BLOCK);
		Class<?> search = Class.forName(PSSMemberPathElemExpression.class.getName() + "$Search");
		Object function = search.getEnumConstants()[0];
		Object declaration = search.getEnumConstants()[1];
		assertEquals("FUNCTION", function.toString());
		assertEquals("DECLARATION", declaration.toString());
		Method searched = PSSMemberPathElemExpression.class.getDeclaredMethod("searched",
			PSSModel.class, search, PSSLexicalScope.class);
		searched.setAccessible(true);
		PSSLexicalScope lex = c_a.lexical();
		assertNull(searched.invoke(e, c_a, function, lex));
		assertSame(act, searched.invoke(e, c_a, declaration, lex));
		assertNull(searched.invoke(e, c_a, function, lex));
	}
}
