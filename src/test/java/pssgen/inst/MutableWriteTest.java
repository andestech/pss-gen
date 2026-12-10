package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import pssgen.cli.PSSGenMain;

/**
 * A mutable component field is modified during solve-time execution and never from a
 * target exec block, directly or indirectly (PSS 3.1 Section 9.1.6): each write form on a
 * mutable field of the root component, and on an element or a field of one (Section 9.1.6
 * a)), is an error in a function that a body template calls and legal in every solve exec
 * kind. A field without the qualifier is written only while the component tree is
 * constructed (Section 9.1.4.1 e)): in init_down, in init_up and in the functions they call.
 */
class MutableWriteTest {

	@TempDir
	Path tmp;

	/** One way to write the field: its declaration and the statement that writes it. */
	static final class Form {
		final String name;
		final String type;
		final String dim;
		final String init;
		/** the statement, with $ for the field as written */
		final String stmt;
		/** the write as the message quotes it, with $ for the field as written; null for the statement */
		final String text;

		Form(String name, String type, String dim, String init, String stmt, String text) {
			this.name = name;
			this.type = type;
			this.dim = dim;
			this.init = init;
			this.stmt = stmt;
			this.text = text;
		}
	}

	private static final String MESSAGE = "PSS-ERROR: [PSS 3.1 Section 9.1.6] A mutable component field is not modified "
		+ "from a target exec block: ";

	private static final String NOT_MUTABLE = "PSS-ERROR: [PSS 3.1 Section 9.1.4.1 (e)] The component field 'pss_top.M' is "
		+ "not declared mutable and shall not be modified after the component tree is constructed (PSS 3.1 Section 9.1.6): ";

	static final List<Form> FORMS = new ArrayList<Form>();
	static {
		FORMS.add(new Form("assign", "bit[8]", "", "3", "$ = 5;", null));
		FORMS.add(new Form("compound", "bit[8]", "", "3", "$ += 1;", null));
		FORMS.add(new Form("bit_select", "bit[8]", "", "3", "$[1] = 1;", null));
		FORMS.add(new Form("list_element", "list<int>", "", "{1, 2, 3}", "$[0] = 4;", null));
		FORMS.add(new Form("array_element", "int", "[2]", "{1, 2}", "$[1] = 4;", null));
		FORMS.add(new Form("map_element", "map<string, int>", "", "{\"a\" : 1}", "$[\"a\"] = 2;", null));
		FORMS.add(new Form("struct_field", "st_s", "", null, "$.x = 5;", null));
		FORMS.add(new Form("nested_struct_field", "st_s", "", null, "$.inner.y = 5;", null));
		FORMS.add(new Form("list_push_back", "list<int>", "", "{1, 2, 3}", "$.push_back(9);", null));
		FORMS.add(new Form("list_pop_front", "list<int>", "", "{1, 2, 3}", "$.pop_front();", null));
		FORMS.add(new Form("list_shuffle", "list<int>", "", "{1, 2, 3}", "$.shuffle();", null));
		FORMS.add(new Form("map_insert", "map<string, int>", "", "{\"a\" : 1}", "$.insert(\"b\", 2);", null));
		FORMS.add(new Form("set_delete", "set<int>", "", "{1}", "$.delete(1);", null));
		FORMS.add(new Form("struct_list_field_push_back", "st_s", "", null, "$.l.push_back(1);", null));
		FORMS.add(new Form("through_parameter", "list<int>", "", "{1}", "touch($);", "p.push_back(2)"));
	}

	private static final String DECLS = "struct in_s {\n    int y = 1;\n};\nstruct st_s {\n    int x = 1;\n    in_s inner;\n"
		+ "    list<int> l;\n};\nfunction void touch(list<int> p) {\n    p.push_back(2);\n}\n";

	/** Where the write is. */
	enum Where {
		/** a component function that the body template calls */
		TEMPLATE_COMPONENT_FUNCTION,
		/** a package function that the body template calls; it writes the field by its path */
		TEMPLATE_PACKAGE_FUNCTION,
		INIT_DOWN, INIT_UP,
		/** a component function that exec init_up calls */
		INIT_UP_FUNCTION,
		PRE_SOLVE, POST_SOLVE,
		/** a component function that exec post_solve calls */
		POST_SOLVE_FUNCTION
	}

	/** True for a write evaluated while the component tree is constructed. */
	private static boolean inConstruction(Where w) {
		return w == Where.INIT_DOWN || w == Where.INIT_UP || w == Where.INIT_UP_FUNCTION;
	}

	/** True for a write evaluated in a target exec block. */
	private static boolean fromTarget(Where w) {
		return w == Where.TEMPLATE_COMPONENT_FUNCTION || w == Where.TEMPLATE_PACKAGE_FUNCTION;
	}

	/**
	 * The input for one case and the write as the message quotes it.
	 *
	 * @return { test.pss, quoted write, the statement that writes, as written }
	 */
	static String[] input(Form f, Where where) {
		String ref = where == Where.TEMPLATE_PACKAGE_FUNCTION ? "pss_top.M"
			: where == Where.PRE_SOLVE || where == Where.POST_SOLVE ? "comp.M" : "M";
		String stmt = f.stmt.replace("$", ref);
		StringBuilder pss = new StringBuilder(DECLS);
		if (where == Where.TEMPLATE_PACKAGE_FUNCTION)
			pss.append("function int w() {\n    ").append(stmt).append("\n    return 0;\n}\n");
		pss.append("component pss_top {\n    mutable ").append(f.type).append(" M").append(f.dim)
			.append(f.init != null ? " = " + f.init : "").append(";\n");
		if (where == Where.TEMPLATE_COMPONENT_FUNCTION || where == Where.POST_SOLVE_FUNCTION
				|| where == Where.INIT_UP_FUNCTION)
			pss.append("    function int w() {\n        ").append(stmt).append("\n        return 0;\n    }\n");
		if (where == Where.INIT_DOWN || where == Where.INIT_UP)
			pss.append("    exec ").append(where == Where.INIT_DOWN ? "init_down" : "init_up").append(" {\n        ")
				.append(stmt).append("\n    }\n");
		if (where == Where.INIT_UP_FUNCTION)
			pss.append("    int w0;\n    exec init_up {\n        w0 = w();\n    }\n");
		pss.append("    action root_a {\n        int r = 0;\n");
		if (where == Where.PRE_SOLVE || where == Where.POST_SOLVE)
			pss.append("        exec ").append(where == Where.PRE_SOLVE ? "pre_solve" : "post_solve").append(" {\n            ")
				.append(stmt).append("\n        }\n");
		if (where == Where.POST_SOLVE_FUNCTION)
			pss.append("        exec post_solve {\n            r = comp.w();\n        }\n");
		String call = where == Where.TEMPLATE_COMPONENT_FUNCTION ? " w={{comp.w()}}"
			: where == Where.TEMPLATE_PACKAGE_FUNCTION ? " w={{w()}}" : "";
		pss.append("        exec body ASM = \"\"\"r={{r}}").append(call).append("\"\"\";\n    }\n}\n");
		String text = f.text != null ? f.text : stmt.replace(";", "");
		// a write in a called function is located at its statement there, which the quoted text names
		return new String[] { pss.toString(), text, f.text != null ? f.text + ";" : stmt };
	}

	static Stream<Arguments> cases() {
		List<Arguments> list = new ArrayList<Arguments>();
		for (Form f : FORMS) {
			for (Where w : Where.values())
				list.add(Arguments.of(f.name, w));
		}
		return list.stream();
	}

	/** exit status and stdout without the elapsed-time prefix */
	private String[] run(String pss) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, pss.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		String[] args = { "-seed", "1", in.toString(), "-o", out.toString(), "-root", "pss_top::root_a" };
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args, o, o);
		}
		return new String[] { String.valueOf(status), bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "") };
	}

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("cases")
	void writeFromTargetIsAnError(String form, Where where) throws Exception {
		Form f = FORMS.stream().filter(x -> x.name.equals(form)).findFirst().get();
		String[] in = input(f, where);
		String[] r = run(in[0]);
		if (!fromTarget(where)) {
			assertEquals("0", r[0], in[0] + "\n" + r[1]);
			return;
		}
		assertEquals("1", r[0], in[0] + "\n" + r[1]);
		String[] lines = r[1].split("\n");
		assertEquals(StatementLocation.located(MESSAGE + "'" + in[1] + "'", tmp.resolve("test.pss"), in[0], in[2]),
			lines[lines.length - 1], in[0]);
	}

	/**
	 * The same writes on a field without the qualifier are legal while the component tree
	 * is constructed and an error after it, in solve and target exec blocks alike.
	 */
	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("cases")
	void writeToAFieldThatIsNotMutableAfterConstructionIsAnError(String form, Where where) throws Exception {
		Form f = FORMS.stream().filter(x -> x.name.equals(form)).findFirst().get();
		String[] in = input(f, where);
		String pss = in[0].replace("mutable ", "");
		String[] r = run(pss);
		if (inConstruction(where)) {
			assertEquals("0", r[0], pss + "\n" + r[1]);
			return;
		}
		assertEquals("1", r[0], pss + "\n" + r[1]);
		String[] lines = r[1].split("\n");
		assertEquals(StatementLocation.located(NOT_MUTABLE + "'" + in[1] + "'", tmp.resolve("test.pss"), pss, in[2]),
			lines[lines.length - 1], pss);
	}

	/**
	 * The qualifier is not applied to a component instance field, an element of a
	 * component array included (PSS 3.1 Section 9.1.6 b)); the fields of the component
	 * take their own.
	 */
	@Test
	void mutableComponentInstanceFieldIsAnError() throws Exception {
		String sub = "component sub_c {\n    mutable int k = 1;\n}\n";
		String top = "component pss_top {\n    %s\n    action root_a {\n        exec body ASM = \"\"\"k={{comp.s.k}}\"\"\";\n"
			+ "    }\n}\n";
		for (String decl : List.of("mutable sub_c s;", "mutable sub_c s, t[2];", "public mutable sub_c s;")) {
			String[] r = run(sub + String.format(top, decl));
			assertEquals("1", r[0], r[1]);
			String[] lines = r[1].split("\n");
			String last = lines[lines.length - 1];
			assertTrue(last.matches("PSS-ERROR: \\[PSS 3\\.1 Section 9\\.1\\.6\\] .*test\\.pss:5:4: "
				+ Pattern.quote("The mutable qualifier is not applied to a component instance field: '"
				+ decl.replace(" ", "") + "'")), last);
		}
		String[] r = run(sub + String.format(top, "sub_c s;"));
		assertEquals("0", r[0], r[1]);
	}
}
