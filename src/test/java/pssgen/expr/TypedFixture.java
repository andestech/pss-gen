package pssgen.expr;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;

import pssgen.cli.PSSGenMain;
import pssgen.frontend.PSSGenVisitor;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSAttrField;
import pssgen.model.PSSComponentModel;
import pssgen.model.PSSModel;
import pssgen.parser.PSSLexer;
import pssgen.parser.PSSParser;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A model with a field of each kind that a path names, a function with a parameter and a
 * local, and its instances: the root component, the root action, chosen in it, and an
 * action with an input. Expressions are parsed as an exec block writes them, without a
 * file.
 */
final class TypedFixture {

	static final String SOURCE = String.join("\n",
		"package p {",
		"    pure function int ratio(int d) {",
		"        int z = d - 4;",
		"        return 8 / z;",
		"    }",
		"    static const bit[4] M = 15;",
		"    static const int[8] K = ratio(4);",
		"    function bit[8] pf(int a) {",
		"        return a;",
		"    }",
		"}",
		"enum color_e { RED, GREEN = 4, BLUE = 9 };",
		"struct s_s {",
		"    bit[4] f4;",
		"    int[3] arr3[2];",
		"}",
		"buffer data_b {",
		"    bit[10] d10;",
		"}",
		"component pss_top {",
		"    bit[8] cfield;",
		"    function bit[16] cf(int a) {",
		"        return a;",
		"    }",
		"    function s_s smk() {",
		"        s_s r;",
		"        return r;",
		"    }",
		"    function s_s sa(bit[4] a) {",
		"        s_s r;",
		"        r.f4 = a;",
		"        return r;",
		"    }",
		"    function int[6] loc(bit[5] q) {",
		"        int[7] w = q;",
		"        return w;",
		"    }",
		"    function int r8(list<int[8]> a) {",
		"        return a[0];",
		"    }",
		"    function int rn(array<int[8], p::M> a) {",
		"        return a[0];",
		"    }",
		"    function list<int[8]> mk() {",
		"        list<int[8]> r;",
		"        return r;",
		"    }",
		"    function list<string> ms() {",
		"        list<string> r;",
		"        return r;",
		"    }",
		"    action sub_a {",
		"        bit[12] y12;",
		"    }",
		"    action cons_a {",
		"        input data_b din;",
		"    }",
		"    action root_a {",
		"        bit[4] n4;",
		"        bit[4] a4;",
		"        bit[4] b4;",
		"        int[3] i3;",
		"        int[3] p1;",
		"        int[3] p3;",
		"        int[3] m4;",
		"        int[3] p2;",
		"        bit[8] x8;",
		"        bit[12] y12;",
		"        bit[8] a8;",
		"        bit[8] b8;",
		"        bit[32] xa;",
		"        bit[32] a5;",
		"        bit[32] b10;",
		"        bool b;",
		"        color_e c;",
		"        s_s st;",
		"        list<bit[8]> l8;",
		"        array<int[4], 3> ar4;",
		"        map<bit[4], int[6]> mp;",
		"        set<bit[5]> s5;",
		"        string str;",
		"        int[7] fixed[2];",
		"        bit[2] x2;",
		"        bit[2] y2;",
		"        bit[2] z2;",
		"        int[3] a3;",
		"        int[3] b3;",
		"        int[3] c3;",
		"        int[3] d3;",
		"        list<int> my_list;",
		"        list<int[8]> li8;",
		"        bit[32] x32;",
		"        int iy32;",
		"        int[8] s8;",
		"        sub_a h;",
		"        activity {",
		"            h;",
		"        }",
		"    }",
		"}",
		"");

	final PSSRun run;
	final PSSModel model;
	final PSSComponentInst top;
	final PSSActionInst root;
	final PSSActionInst cons;

	TypedFixture(Path dir) throws Exception {
		Path in = dir.resolve("test.pss");
		Files.write(in, SOURCE.getBytes(StandardCharsets.UTF_8));
		run = new PSSRun(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
		run.random().initRandom(1);
		ArrayList<String> files = new ArrayList<String>();
		files.add(in.toString());
		model = PSSGenMain.createModel(run, PSSGenMain.parseFiles(run, files));
		PSSComponentModel top_model = ((PSSActionModel) model.findObject("pss_top::root_a")).getComp();
		top = top_model.declInst(top_model.getId(), true, run);
		top.init_down();
		top.init_up();
		run.endConstruction();
		root = action("pss_top::root_a");
		cons = action("pss_top::cons_a");
	}

	/** An action instance under the root component, with its fields, as a traversal makes them. */
	private PSSActionInst action(String type) {
		PSSActionModel m = (PSSActionModel) model.findObject(type);
		PSSActionInst a = m.declInst(true);
		top.addInst(a);
		a.chooseContext();
		for (PSSAttrField field : m.getAttrfield())
			field.eval(a);
		return a;
	}

	/** The expression as an exec block writes it. */
	static PSSExpression expr(String text) {
		return expr(text, PSSScope.Context.EXEC_BLOCK);
	}

	/** The expression as it is written in the context ctx. */
	static PSSExpression expr(String text, PSSScope.Context ctx) {
		PSSParser parser = new PSSParser(new CommonTokenStream(new PSSLexer(CharStreams.fromString(text))));
		PSSGenVisitor visitor = new PSSGenVisitor(new PSSModel(""), ctx);
		return (PSSExpression) visitor.visit(parser.expression());
	}

	/** The field id of the root action. */
	PSSInst field(String id) {
		return root.findInstanceUnder(id);
	}

	void set(String id, long v) {
		field(id).assign(new PSSIntVal(java.math.BigInteger.valueOf(v)));
	}

	void set(String id, PSSVal v) {
		field(id).assign(v);
	}

	/** The number of instances at and under inst. */
	static int count(PSSInst inst) {
		int n = 1;
		for (PSSInst c : inst.getInsts())
			n += count(c);
		return n;
	}
}
