package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * Annotations (PSS 3.1 Section 7.13): usages are parsed and disregarded, an element
 * annotation needs an element after it in its scope, and an annotation declaration has
 * an annotation type as its super type and attributes of plain-data type.
 */
class AnnotationTest {

	@TempDir
	Path tmp;

	/** Writes files as f0.pss, f1.pss, ..., runs PSSGen on them with options and returns the exit status; log takes the output. */
	private int invoke(ByteArrayOutputStream log, List<String> options, String... files) throws Exception {
		List<String> args = new ArrayList<>();
		for (int i = 0; i < files.length; i++) {
			Path f = tmp.resolve("f" + i + ".pss");
			Files.write(f, files[i].getBytes(StandardCharsets.UTF_8));
			args.add(f.toString());
		}
		args.addAll(options);
		try (PrintStream o = new PrintStream(log, true, "UTF-8")) {
			return PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
	}

	/** Runs files, which must fail, and returns the output without its time stamps and directory. */
	private String run(String... files) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int status = invoke(out, List.of("-o", tmp.resolve("test.s").toString(), "-root", "pss_top::root_a"), files);
		String text = out.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "[T] ");
		assertEquals(1, status, text);
		return text.replace(tmp.toString() + "/", "");
	}

	/** Runs files, which must succeed, and returns the test file written. */
	private String generate(String... files) throws Exception {
		Path out = tmp.resolve("test.s");
		ByteArrayOutputStream log = new ByteArrayOutputStream();
		int status = invoke(log, List.of("-o", out.toString(), "-root", "pss_top::root_a"), files);
		assertEquals(0, status, log.toString("UTF-8"));
		return new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
	}

	private static String error(String where, String text) {
		return "[T] PSS-ERROR: [PSS 3.1 Section 7.13] " + where + ": " + text + "\n";
	}

	private static final String TOP = "component pss_top {\n    action root_a { }\n}\n";

	/**
	 * An element annotation at the end of each kind of scope, also of the branch of an if
	 * before its else, of a match choice before the next choice and of a select branch
	 * before the next branch; the location is that of its '@'.
	 */
	@Test
	void annotationWithoutElementAtTheEndOfItsScope() throws Exception {
		String[][] cases = {
			{ "annotation a { }\n" + TOP + "@a\n", "f0.pss:5:0", "a" },
			{ "annotation a { }\npackage p {\n    @a\n}\n" + TOP, "f0.pss:3:4", "a" },
			{ "annotation a { int x; }\nannotation b {\n    int y;\n    @a {.x = 1}\n}\n" + TOP, "f0.pss:4:4", "a" },
			{ "package p {\n    annotation a { }\n}\ncomponent pss_top {\n    action root_a { }\n    @p::a\n}\n",
				"f0.pss:6:4", "p::a" },
			{ "annotation a { }\ncomponent pss_top {\n    struct s {\n        int x;\n        @a\n    }\n"
				+ "    action root_a { }\n}\n", "f0.pss:5:8", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        exec post_solve {\n            @a\n"
				+ "        }\n    }\n}\n", "f0.pss:5:12", "a" },
			{ "annotation a { }\nfunction void f() {\n    @a\n}\n" + TOP, "f0.pss:3:4", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action sub_a { }\n    action root_a {\n"
				+ "        activity {\n            do sub_a;\n            @a\n        }\n    }\n}\n", "f0.pss:7:12", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int x;\n"
				+ "        constraint {\n            x > 0;\n            @a\n        }\n    }\n}\n", "f0.pss:7:12", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int y;\n        exec post_solve {\n"
				+ "            if (y > 0) @a else y = 1;\n        }\n    }\n}\n", "f0.pss:6:23", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action sub_a { }\n    action root_a {\n        rand int y;\n"
				+ "        activity {\n            if (y > 0) @a else do sub_a;\n        }\n    }\n}\n", "f0.pss:7:23", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int x;\n"
				+ "        constraint {\n            if (x > 0) @a else x < 5;\n        }\n    }\n}\n", "f0.pss:6:23", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int y;\n        exec post_solve {\n"
				+ "            match (y) {\n                [1]: @a\n                default: y = 1;\n            }\n"
				+ "        }\n    }\n}\n", "f0.pss:7:21", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action sub_a { }\n    action root_a {\n        rand int y;\n"
				+ "        activity {\n            match (y) {\n                [1]: @a\n                [2]: do sub_a;\n"
				+ "            }\n        }\n    }\n}\n", "f0.pss:8:21", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action sub_a { }\n    action root_a {\n        rand int y;\n"
				+ "        activity {\n            select {\n                [1]: @a\n                [2]: do sub_a;\n"
				+ "            }\n        }\n    }\n}\n", "f0.pss:8:21", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    action sub_a { }\n    action root_a {\n        rand int y;\n"
				+ "        activity {\n            select {\n                (y > 0): @a\n                (y <= 0): do sub_a;\n"
				+ "            }\n        }\n    }\n}\n", "f0.pss:8:25", "a" },
		};
		for (String[] c : cases) {
			assertEquals(error(c[1], "annotation '@" + c[2] + "' is not followed by an element in its scope"), run(c[0]), c[0]);
		}
	}

	/**
	 * A syntax error at '(', '[' or 'default' after an annotation that is not the body of
	 * a match choice or select branch is an error in what follows the annotation, which
	 * has its element; it keeps the syntax error at that token.
	 */
	@Test
	void syntaxErrorAfterAnAnnotationWithAnElement() throws Exception {
		String[][] cases = {
			{ "annotation a { string d; }\ncomponent pss_top {\n    @a(.d = \"root\")\n    action root_a { }\n}\n",
				"f0.pss:3:6" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int x;\n"
				+ "        @a (x > 1);\n    }\n}\n", "f0.pss:5:11" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int x;\n"
				+ "        @a default x == 1;\n    }\n}\n", "f0.pss:5:11" },
		};
		for (String[] c : cases) {
			String out = run(c[0]);
			assertTrue(out.startsWith("[T] PSS-ERROR: [SYNTAX] " + c[1] + " "), c[0] + out);
		}
	}

	/** The type of an annotation without an element may carry template parameter values. */
	@Test
	void annotationWithTemplateValuesWithoutElement() throws Exception {
		assertEquals(error("f0.pss:3:8", "annotation '@a<1,b<2>>' is not followed by an element in its scope"),
			run("component pss_top {\n    action root_a {\n        @a<1, b<2>> {.x = 1}\n    }\n}\n"));
	}

	/** Of several annotations without an element, the first is reported. */
	@Test
	void firstOfSeveralAnnotationsWithoutElementIsReported() throws Exception {
		assertEquals(error("f0.pss:5:8", "annotation '@a' is not followed by an element in its scope"),
			run("annotation a { }\nannotation b { }\ncomponent pss_top {\n    action root_a {\n        @a @b\n    }\n}\n"));
	}

	/**
	 * The parameters of a usage are not checked, as no annotation type is recognized: a
	 * construct that PSSGen does not implement, such as a floating-point constant, is
	 * disregarded with them, and so is the name of a type that is not declared.
	 */
	@Test
	void usageParametersAreDisregarded() throws Exception {
		generate("annotation a { float64 f; }\ncomponent pss_top {\n    @a {.f = 1.5}\n    action root_a { }\n"
			+ "    @unknown_s {.x = 1}\n    action sub_a { }\n}\n");
	}

	/**
	 * A '(' after an annotation starts its element where it can, as in a constraint;
	 * there it does not end the scope of the annotation.
	 */
	@Test
	void elementStartingWithAParenthesis() throws Exception {
		generate("annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand bit[4] x;\n"
			+ "        constraint {\n            @a (x > 1);\n            @a\n            (x < 3);\n        }\n    }\n}\n");
	}

	/**
	 * A compile assert in an annotation type is visited as in the other scopes, so a
	 * construct that PSSGen does not implement in its expression stops the run.
	 */
	@Test
	void compileAssertInAnAnnotationType() throws Exception {
		generate("annotation a {\n    int v;\n    compile assert (1 > 0, \"one\");\n}\n" + TOP);
		String text = run("annotation a {\n    compile assert (compile has(pss_top), \"need pss_top\");\n}\n" + TOP);
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:2:20: PSSGenVisitor.visitPrimary(): Syntax is not yet supported: 'compilehas(pss_top)'\n", text);
	}

	/** A super type and attribute types may be declared later, also in a later file. */
	@Test
	void typesOfADeclarationMayBeDeclaredLater() throws Exception {
		generate("annotation b : a {\n    list<s_t> l;\n    e_t e;\n}\n" + TOP,
			"annotation a { }\nstruct s_t { int x; }\nenum e_t { A }\n");
	}

	/**
	 * The attribute types of PSS 3.1 Section 7.13, a) of the list after Syntax 19:
	 * plain-data types and collections thereof.
	 */
	@Test
	void attributesOfPlainDataTypes() throws Exception {
		generate("enum e_t { A, B }\nstruct s_t { int x; }\nannotation a {\n    static const int K = 1;\n"
			+ "    bit[8] b;\n    bool f;\n    string s;\n    chandle h;\n    e_t e;\n    s_t st;\n    array<int, 2> ar;\n"
			+ "    list<s_t> l;\n    map<string, list<e_t>> m;\n    set<int> si;\n    int v[4];\n}\n" + TOP);
	}

	/** An attribute of an action, component, flow or resource object, reference or annotation type. */
	@Test
	void attributesOfOtherTypes() throws Exception {
		String decls = "component c_t {\n    action act_a { }\n}\nbuffer buf_b { }\nresource res_r { }\nannotation other_s { }\n"
			+ "function void f();\n";
		String[][] cases = {
			{ "    c_t::act_a x;\n", "x" },
			{ "    c_t x;\n", "x" },
			{ "    buf_b x;\n", "x" },
			{ "    list<res_r> x;\n", "x" },
			{ "    map<int, ref c_t> x, y;\n", "x" },
			{ "    other_s x;\n", "x" },
			{ "    f x;\n", "x" },
		};
		for (String[] c : cases) {
			String input = decls + "annotation a {\n    int ok;\n" + c[0] + "}\n" + TOP;
			assertEquals(error("f0.pss:10:4", "annotation attribute '" + c[1] + "' of 'a' shall be of plain-data type"), run(input), input);
		}
	}

	@Test
	void superTypeThatIsNoAnnotationType() throws Exception {
		assertEquals(error("f0.pss:2:19", "the super type 'pss_top' of annotation 'a' shall be an annotation type"),
			run("package p {\n    annotation a : pss_top { }\n}\n" + TOP));
		assertEquals(error("f0.pss:1:15", "the super type 'none_s' of annotation 'a' shall be an annotation type"),
			run("annotation a : none_s { }\n" + TOP));
	}

	/**
	 * An annotation type is no data type (PSS 3.1 Section 7.13), also through a package
	 * path, as the element of a collection, in a declaration that is never used and when
	 * it is declared after the use; the location is that of the type name.
	 */
	@Test
	void annotationTypeAsADataType() throws Exception {
		String[][] cases = {
			{ "package p {\n    annotation a { }\n}\ncomponent pss_top {\n    action root_a {\n        p::a x;\n    }\n}\n",
				"f0.pss:6:8", "p::a" },
			{ "annotation a { }\ncomponent pss_top {\n    action root_a {\n        list<a> l;\n        rand int y;\n    }\n}\n",
				"f0.pss:4:13", "a" },
			{ "annotation a { }\nfunction int f(a d) { return 1; }\n" + TOP, "f0.pss:2:15", "a" },
			{ "annotation a { }\nfunction a f();\n" + TOP, "f0.pss:2:9", "a" },
			{ "annotation a { }\ncomponent pss_top {\n    struct s {\n        map<int, a> m;\n    }\n"
				+ "    action root_a { }\n}\n", "f0.pss:4:17", "a" },
			{ "component pss_top {\n    action root_a {\n        exec post_solve {\n            a v;\n        }\n    }\n}\n"
				+ "annotation a { }\n", "f0.pss:4:12", "a" },
		};
		for (String[] c : cases) {
			assertEquals(error(c[1], "annotation type '" + c[2] + "' is not a data type"), run(c[0]), c[0]);
		}
	}

	/**
	 * A cast to a named type stops when the visitor reaches it, before a nearer type of
	 * that name declared later is known, so its type is not checked against annotation
	 * types: the enum type declared after the cast is the type here.
	 */
	@Test
	void castToATypeNamedLikeAnAnnotationType() throws Exception {
		String text = run("annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand int y;\n"
			+ "        exec post_solve {\n            y = (a) 2;\n        }\n    }\n    enum a { A }\n}\n");
		assertTrue(text.matches("PSSGenVisitor\\.visitCasting_type\\(\\), Ln\\d+: Cast to enum_type is not yet supported: 'a'\n"), text);
	}

	/** A struct named like an annotation type of another package is a data type. */
	@Test
	void dataTypeNamedLikeAnAnnotationType() throws Exception {
		generate("package p {\n    annotation a { }\n}\nstruct a { int x; }\n" + TOP.replace("{ }", "{\n        a v;\n    }"));
	}

	/**
	 * A struct declared after its use, in a scope nearer to the use than an annotation
	 * type of that name declared before, is the type of the field (PSS 3.1 Section 18.2).
	 */
	@Test
	void nearerDataTypeDeclaredAfterTheUse() throws Exception {
		String out = generate("annotation a { }\ncomponent pss_top {\n    action root_a {\n        rand a v;\n"
			+ "        constraint v.x == 2;\n        exec body ASM = \"\"\"v.x = {{v.x}}\"\"\";\n    }\n"
			+ "    struct a { rand bit[4] x; }\n}\n");
		assertTrue(out.contains("v.x = 2"), out);
	}

	/**
	 * An annotation type cannot be declared outside a package scope (PSS 3.1 Section 7.13,
	 * b) of the list after Syntax 19): a parse error at 'annotation', which gets the
	 * suffix of a reserved keyword as
	 * any keyword that starts a construct where the grammar does not allow it.
	 */
	@Test
	void annotationDeclarationInAComponent() throws Exception {
		String text = run("component pss_top {\n    annotation a { }\n    action root_a { }\n}\n");
		assertTrue(text.startsWith("[T] PSS-ERROR: [SYNTAX] f0.pss:2:4 : "), text);
		assertTrue(text.endsWith("; 'annotation' is a reserved keyword (PSS 3.1 Section 4.4)\n"), text);
	}

	/** extend annotation (PSS 3.1 Section 17.2.1) gets the message of the other extend forms. */
	@Test
	void extendAnnotation() throws Exception {
		String text = run("annotation a { }\nextend annotation a {\n    int x;\n}\n" + TOP);
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:2:0: PSSGenVisitor.visitExtend_stmt(): Syntax is not yet supported: 'extendannotationa{intx;}'\n", text);
	}
}
