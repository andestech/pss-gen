package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import pssgen.cli.PSSGenMain;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSSetModel;

/**
 * Every write to a static constant is an error (PSS 3.1 Sections 18.1.1.1 b), 20.7.3,
 * 20.3.2, 7.9.4): each write form on a constant of a package, a component and an
 * action, and the procedural contexts a write can be in. Every native method of a
 * collection says whether it changes the collection, so that a method added later is
 * checked as well.
 */
class ConstWriteTest {

	@TempDir
	Path tmp;

	/** One way to write a constant: its declaration and the statement that writes it. */
	static final class Form {
		final String name;
		final String type;
		final String dim;
		final String init;
		/** the statement, with $ for the constant as written */
		final String stmt;
		/**
		 * the expected message: %S stands for the statement, # for the constant as a call
		 * message writes it, @ for its name
		 */
		final String message;

		Form(String name, String type, String dim, String init, String stmt, String message) {
			this.name = name;
			this.type = type;
			this.dim = dim;
			this.init = init;
			this.stmt = stmt;
			this.message = message;
		}
	}

	private static final String ASSIGNED = "[PSS 3.1 Section 20.7.3] A static constant is never assigned: ";
	private static final String MODIFIED = "[PSS 3.1 Section 20.7.3] A static constant is never modified: ";

	private static Form assign(String name, String type, String dim, String init, String stmt, String what) {
		return new Form(name, type, dim, init, stmt, ASSIGNED + "'%S' writes " + what + " '@'");
	}

	private static Form modify(String name, String type, String init, String call) {
		return new Form(name, type, "", init, "$." + call + ";", MODIFIED + "'#." + call + "' modifies static const '@'");
	}

	static final List<Form> FORMS = new ArrayList<Form>();
	static {
		FORMS.add(assign("assign", "bit[8]", "", "3", "$ = 5;", "static const"));
		FORMS.add(assign("compound", "bit[8]", "", "3", "$ += 1;", "static const"));
		FORMS.add(assign("compound_or", "bit[8]", "", "3", "$ |= 4;", "static const"));
		FORMS.add(assign("compound_shift", "bit[8]", "", "3", "$ <<= 1;", "static const"));
		FORMS.add(assign("bit_select", "bit[8]", "", "3", "$[1] = 1;", "static const"));
		FORMS.add(assign("list_element", "list<int>", "", "{1, 2, 3}", "$[0] = 4;", "an element of static const"));
		FORMS.add(assign("array_element", "int", "[2]", "{1, 2}", "$[1] = 4;", "an element of static const"));
		FORMS.add(assign("map_element", "map<string, int>", "", "{\"a\" : 1}", "$[\"a\"] = 2;", "an element of static const"));
		FORMS.add(assign("struct_field", "st_s", "", null, "$.x = 5;", "a field of static const"));
		FORMS.add(assign("nested_struct_field", "st_s", "", null, "$.inner.y = 5;", "a field of static const"));
		FORMS.add(modify("list_clear", "list<int>", "{1, 2, 3}", "clear()"));
		FORMS.add(modify("list_delete", "list<int>", "{1, 2, 3}", "delete(0)"));
		FORMS.add(modify("list_insert", "list<int>", "{1, 2, 3}", "insert(0, 9)"));
		FORMS.add(modify("list_pop_front", "list<int>", "{1, 2, 3}", "pop_front()"));
		FORMS.add(modify("list_push_front", "list<int>", "{1, 2, 3}", "push_front(9)"));
		FORMS.add(modify("list_pop_back", "list<int>", "{1, 2, 3}", "pop_back()"));
		FORMS.add(modify("list_push_back", "list<int>", "{1, 2, 3}", "push_back(9)"));
		FORMS.add(modify("list_shuffle", "list<int>", "{1, 2, 3}", "shuffle()"));
		FORMS.add(modify("map_clear", "map<string, int>", "{\"a\" : 1}", "clear()"));
		FORMS.add(modify("map_delete", "map<string, int>", "{\"a\" : 1}", "delete(\"a\")"));
		FORMS.add(modify("map_insert", "map<string, int>", "{\"a\" : 1}", "insert(\"b\", 2)"));
		FORMS.add(modify("set_clear", "set<int>", "{1}", "clear()"));
		FORMS.add(modify("set_delete", "set<int>", "{1}", "delete(1)"));
		FORMS.add(modify("set_insert", "set<int>", "{1}", "insert(2)"));
		FORMS.add(new Form("struct_list_field_push_back", "st_s", "", null, "$.l.push_back(1);",
			MODIFIED + "'#.l.push_back(1)' modifies static const '@'"));
		FORMS.add(new Form("map_missing_key_read", "map<string, int>", "", "{\"a\" : 1}", "r = $[\"zz\"];",
			"[PSS 3.1 Section 7.9.4] A key that a map does not hold references no element: '#[\"zz\"]' on static const '@'"));
		FORMS.add(new Form("map_missing_key_write", "map<string, int>", "", "{\"a\" : 1}", "$[\"zz\"] = 1;",
			"[PSS 3.1 Section 7.9.4] A key that a map does not hold references no element: '#[\"zz\"]' on static const '@'"));
	}

	private static final String STRUCTS = "struct in_s {\n    int y = 1;\n};\nstruct st_s {\n    int x = 1;\n    in_s inner;\n"
		+ "    list<int> l;\n};\n";

	/** Where the constant is declared. */
	enum Scope {
		PACKAGE, COMPONENT, ACTION
	}

	/** Where the write is. */
	enum Where {
		POST_SOLVE, PRE_SOLVE, PACKAGE_FUNCTION, COMPONENT_FUNCTION, INIT_DOWN, CONST_INITIALIZER
	}

	/**
	 * The input for one case and its expected message.
	 *
	 * @return { test.pss, expected message, the statement that writes }
	 */
	static String[] input(Form f, Scope scope, Where where) {
		String decl = (scope == Scope.PACKAGE ? "const " : "static const ") + f.type + " K" + f.dim
			+ (f.init != null ? " = " + f.init : "") + ";";
		// how the statement names the constant, and how a method-call message writes it
		String ref;
		String called;
		String name;
		if (scope == Scope.PACKAGE) {
			ref = "p::K";
			called = "K";
			name = "p::K";
		} else if (scope == Scope.COMPONENT) {
			boolean outside = where == Where.PACKAGE_FUNCTION || where == Where.CONST_INITIALIZER;
			ref = outside ? "pss_top::K" : "K";
			called = "K";
			name = "pss_top::K";
		} else {
			ref = "K";
			called = "K";
			name = "pss_top::root_a::K";
		}
		String stmt = f.stmt.replace("$", ref);
		StringBuilder pss = new StringBuilder(STRUCTS);
		pss.append("package p {\n");
		if (scope == Scope.PACKAGE)
			pss.append("    ").append(decl).append("\n");
		pss.append("}\n");
		String run_stmt = stmt;
		if (where == Where.PACKAGE_FUNCTION) {
			pss.append("function void w() {\n    int r = 0;\n    ").append(stmt).append("\n}\n");
			run_stmt = "w();";
		} else if (where == Where.CONST_INITIALIZER) {
			pss.append("function int w() {\n    int r = 0;\n    ").append(stmt).append("\n    return 1;\n}\n");
			pss.append("pure function int pw() {\n    return w();\n}\n");
			pss.append("static const int Z = pw();\n");
			run_stmt = "r = Z;";
		}
		pss.append("component pss_top {\n");
		if (scope == Scope.COMPONENT)
			pss.append("    ").append(decl).append("\n");
		if (where == Where.COMPONENT_FUNCTION) {
			pss.append("    function void w() {\n        int r = 0;\n        ").append(stmt).append("\n    }\n");
			run_stmt = "w();";
		}
		if (where == Where.INIT_DOWN)
			pss.append("    exec init_down {\n        int r = 0;\n        ").append(stmt).append("\n    }\n");
		pss.append("    action root_a {\n");
		if (scope == Scope.ACTION)
			pss.append("        ").append(decl).append("\n");
		pss.append("        int r = 0;\n");
		if (where != Where.INIT_DOWN)
			pss.append("        exec ").append(where == Where.PRE_SOLVE ? "pre_solve" : "post_solve").append(" {\n            ")
				.append(run_stmt).append("\n        }\n");
		pss.append("        exec body ASM = \"\"\"r={{r}}\"\"\";\n    }\n}\n");
		String msg = f.message.replace("%S", stmt.replace(";", "")).replace("#", called).replace("@", name);
		if (where == Where.CONST_INITIALIZER)
			msg += " (while evaluating static const 'Z = pw()')";
		return new String[] { pss.toString(), msg, stmt };
	}

	static Stream<Arguments> cases() {
		List<Arguments> list = new ArrayList<Arguments>();
		for (Form f : FORMS) {
			for (Scope s : Scope.values())
				list.add(Arguments.of(f.name, s, Where.POST_SOLVE));
		}
		for (String n : List.of("assign", "map_element", "struct_field", "list_push_back", "map_missing_key_read")) {
			Form f = FORMS.stream().filter(x -> x.name.equals(n)).findFirst().get();
			for (Scope s : Scope.values()) {
				for (Where w : Where.values()) {
					if (w == Where.POST_SOLVE)
						continue;
					// an action's constant is visible in the action only
					if (s == Scope.ACTION && w != Where.PRE_SOLVE)
						continue;
					list.add(Arguments.of(f.name, s, w));
				}
			}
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

	@ParameterizedTest(name = "{0} {1} {2}")
	@MethodSource("cases")
	void writeIsAnError(String form, Scope scope, Where where) throws Exception {
		Form f = FORMS.stream().filter(x -> x.name.equals(form)).findFirst().get();
		String[] in = input(f, scope, where);
		String[] r = run(in[0]);
		assertEquals("1", r[0], in[0] + "\n" + r[1]);
		String[] lines = r[1].split("\n");
		assertEquals(StatementLocation.located("PSS-ERROR: " + in[1], tmp.resolve("test.pss"), in[0], in[2]),
			lines[lines.length - 1], in[0]);
	}

	/** The same inputs without the constant are legal: the error comes from the constant alone. */
	@Test
	void sameWritesOnAFieldAreLegal() throws Exception {
		for (Form f : FORMS) {
			if (f.name.startsWith("map_missing_key"))
				continue;
			String pss = input(f, Scope.ACTION, Where.POST_SOLVE)[0].replace("static const ", "");
			String[] r = run(pss);
			assertEquals("0", r[0], pss + "\n" + r[1]);
		}
	}

	/** Every native method of every collection is classified as changing it or not. */
	@Test
	void everyCollectionMethodIsClassified() {
		PSSIntModel i = new PSSIntModel(32, true);
		Map<String, Set<String>> mutating = new TreeMap<String, Set<String>>();
		Map<String, Set<String>> reading = new TreeMap<String, Set<String>>();
		for (PSSInst c : List.of(new PSSListInst("l", new PSSListModel(i)), new PSSMapInst("m", new PSSMapModel(i, i)),
			new PSSSetInst("s", new PSSSetModel(i)), PSSArrayInst.ofElementDataType("a", i, 2, false))) {
			String k = c.getClass().getSimpleName();
			mutating.put(k, new TreeSet<String>());
			reading.put(k, new TreeSet<String>());
			for (Map.Entry<String, PSSInst.NativeMethod> e : c.m_native_methods.entrySet()) {
				assertEquals(e.getValue().m_mutates, c.methodMutates(e.getKey()));
				(e.getValue().m_mutates ? mutating : reading).get(k).add(e.getKey());
			}
		}
		assertEquals("{PSSArrayInst=[], PSSListInst=[clear, delete, insert, pop_back, pop_front, push_back, push_front, shuffle],"
			+ " PSSMapInst=[clear, delete, insert], PSSSetInst=[clear, delete, insert]}", mutating.toString());
		assertEquals("{PSSArrayInst=[size, sum, to_list, to_set], PSSListInst=[size, to_set], PSSMapInst=[keys, size, values],"
			+ " PSSSetInst=[size, to_list]}", reading.toString());
	}
}
