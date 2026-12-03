package pssgen.inst;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import pssgen.cli.PSSGenMain;

/**
 * Every write to a const parameter in the body of its function is an error (PSS 3.1
 * Section 20.2.3): each write form of {@link ConstWriteTest#FORMS} on a parameter of a
 * package function and of a component function, and in a function a static const
 * initializer calls, whatever the caller passes: a variable, a static constant or a
 * literal. The same bodies without const are legal.
 */
class ConstParameterWriteTest {

	@TempDir
	Path tmp;

	/** What the caller passes to the const parameter. */
	enum Arg {
		VARIABLE, STATIC_CONST, LITERAL
	}

	/** Where the function is declared and from where it is called. */
	enum Where {
		PACKAGE_FUNCTION, COMPONENT_FUNCTION, CONST_INITIALIZER
	}

	private static final String ASSIGNED = "[PSS 3.1 Section 20.2.3] A const parameter is never assigned in the function body: ";
	private static final String MODIFIED = "[PSS 3.1 Section 20.2.3] A const parameter is never modified in the function body: ";

	/** The type of the parameter of form f: an array is written as array<T, N>. */
	private static String type(ConstWriteTest.Form f) {
		return f.dim.isEmpty() ? f.type : "array<" + f.type + ", " + f.dim.substring(1, f.dim.length() - 1) + ">";
	}

	/** The expected message for form f, with the statement as written without its ';'. */
	private static String message(ConstWriteTest.Form f, String stmt) {
		String param = "const parameter 'K' of 'w'";
		if (f.message.contains("is never modified"))
			return MODIFIED + "'" + stmt + "' modifies " + (f.name.startsWith("struct_") ? "a field of " : "") + param;
		String what = f.message.contains("an element of") || f.name.equals("map_missing_key_write") ? "an element of "
			: f.message.contains("a field of") ? "a field of " : "";
		return ASSIGNED + "'" + stmt + "' writes " + what + param;
	}

	/**
	 * The input for one case and its expected message.
	 *
	 * @return { test.pss, expected message, the statement that writes }
	 */
	static String[] input(ConstWriteTest.Form f, Arg arg, Where where, boolean is_const) {
		String stmt = f.stmt.replace("$", "K");
		String param = (is_const ? "const " : "") + type(f) + " K";
		String value = arg == Arg.LITERAL ? f.init : arg == Arg.STATIC_CONST ? "pss_top::A" : "A";
		StringBuilder pss = new StringBuilder("struct in_s {\n    int y = 1;\n};\nstruct st_s {\n    int x = 1;\n    in_s inner;\n"
			+ "    list<int> l;\n};\n");
		String run_stmt;
		if (where == Where.PACKAGE_FUNCTION) {
			pss.append("function void w(").append(param).append(") {\n    int r = 0;\n    ").append(stmt).append("\n}\n");
			run_stmt = "w(" + value + ");";
		} else if (where == Where.CONST_INITIALIZER) {
			pss.append("function int w(").append(param).append(") {\n    int r = 0;\n    ").append(stmt)
				.append("\n    return 1;\n}\n");
			pss.append("pure function int pw() {\n    return w(").append(value).append(");\n}\n");
			pss.append("static const int Z = pw();\n");
			run_stmt = "r = Z;";
		} else {
			run_stmt = "comp.w(" + value + ");";
		}
		pss.append("component pss_top {\n");
		if (arg == Arg.STATIC_CONST)
			pss.append("    static const ").append(f.type).append(" A").append(f.dim)
				.append(f.init != null ? " = " + f.init : "").append(";\n");
		if (where == Where.COMPONENT_FUNCTION)
			pss.append("    function void w(").append(param).append(") {\n        int r = 0;\n        ").append(stmt)
				.append("\n    }\n");
		pss.append("    action root_a {\n");
		if (arg == Arg.VARIABLE)
			pss.append("        ").append(f.type).append(" A").append(f.dim).append(f.init != null ? " = " + f.init : "")
				.append(";\n");
		pss.append("        int r = 0;\n");
		pss.append("        exec post_solve {\n            ").append(run_stmt).append("\n        }\n");
		pss.append("        exec body ASM = \"\"\"r={{r}}\"\"\";\n    }\n}\n");
		String msg = message(f, stmt.replace(";", ""));
		if (where == Where.CONST_INITIALIZER)
			msg += " (while evaluating static const 'Z = pw()')";
		return new String[] { pss.toString(), msg, stmt };
	}

	/** The forms that write; a read of a missing key is no write. */
	private static List<ConstWriteTest.Form> writes() {
		List<ConstWriteTest.Form> list = new ArrayList<ConstWriteTest.Form>();
		for (ConstWriteTest.Form f : ConstWriteTest.FORMS)
			if (!f.name.equals("map_missing_key_read"))
				list.add(f);
		return list;
	}

	static Stream<Arguments> cases() {
		List<Arguments> list = new ArrayList<Arguments>();
		for (ConstWriteTest.Form f : writes()) {
			for (Where w : Where.values()) {
				for (Arg a : Arg.values()) {
					// a static const initializer names no action field; a struct has no literal here
					if (w == Where.CONST_INITIALIZER && a == Arg.VARIABLE)
						continue;
					if (a == Arg.LITERAL && f.init == null)
						continue;
					list.add(Arguments.of(f.name, a, w));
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

	private static ConstWriteTest.Form form(String name) {
		return ConstWriteTest.FORMS.stream().filter(x -> x.name.equals(name)).findFirst().get();
	}

	@ParameterizedTest(name = "{0} {1} {2}")
	@MethodSource("cases")
	void writeIsAnError(String form, Arg arg, Where where) throws Exception {
		String[] in = input(form(form), arg, where, true);
		String[] r = run(in[0]);
		assertEquals("1", r[0], in[0] + "\n" + r[1]);
		String[] lines = r[1].split("\n");
		assertEquals(StatementLocation.located("PSS-ERROR: " + in[1], tmp.resolve("test.pss"), in[0], in[2]),
			lines[lines.length - 1], in[0]);
	}

	/**
	 * The same bodies on a parameter without const, given a variable, are legal: the error
	 * comes from const alone. A key-adding store adds the key.
	 */
	@Test
	void sameWritesWithoutConstAreLegal() throws Exception {
		for (ConstWriteTest.Form f : writes()) {
			for (Where w : List.of(Where.PACKAGE_FUNCTION, Where.COMPONENT_FUNCTION)) {
				String pss = input(f, Arg.VARIABLE, w, false)[0];
				String[] r = run(pss);
				assertEquals("0", r[0], pss + "\n" + r[1]);
			}
		}
	}

	/** A value computed from a const parameter, a copy or a new collection, may be changed. */
	@Test
	void computedValuesMayBeChanged() throws Exception {
		String pss = "function int f(const list<int> l, const map<string, int> m) {\n    list<int> t = l;\n    t.push_back(4);\n"
			+ "    l.to_set().insert(9);\n    m.keys().clear();\n    m.values().push_back(1);\n    return t.size() * 10 + l.size();\n}\n"
			+ "component pss_top {\n    action root_a {\n        list<int> a;\n        map<string, int> b;\n        int r = 0;\n"
			+ "        exec post_solve {\n            a = {1, 2, 3};\n            r = f(a, b);\n        }\n"
			+ "        exec body ASM = \"\"\"r={{r}}\"\"\";\n    }\n}\n";
		String[] r = run(pss);
		assertEquals("0", r[0], pss + "\n" + r[1]);
		assertEquals("r=43", Files.readString(tmp.resolve("test.s")).trim());
	}

	/** A local variable is written freely; a const parameter read through a foreach index is legal. */
	@Test
	void localsMayBeWritten() throws Exception {
		String pss = "function int f(const array<int, 2> a) {\n    int s = 0;\n    foreach (a[i]) {\n        s += a[i];\n    }\n"
			+ "    return s;\n}\ncomponent pss_top {\n    action root_a {\n        array<int, 2> x;\n        int r = 0;\n"
			+ "        exec post_solve {\n            x[0] = 2;\n            x[1] = 3;\n            r = f(x);\n        }\n"
			+ "        exec body ASM = \"\"\"r={{r}}\"\"\";\n    }\n}\n";
		String[] r = run(pss);
		assertEquals("0", r[0], pss + "\n" + r[1]);
		assertEquals("r=5", Files.readString(tmp.resolve("test.s")).trim());
	}
}
