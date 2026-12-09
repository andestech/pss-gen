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
 * Inputs with several constructs that PSSGenVisitor rejects report all of them at once;
 * a PSS 3.1 construct that PSSGen parses but does not implement is reported by the scan
 * even when it is the only one.
 */
class PSSUnsupportedScanTest {

	@TempDir
	Path tmp;

	private String run(String... files) throws Exception {
		return run(true, files);
	}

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

	/** noOutput: the run stops before it writes the test file */
	private String run(boolean noOutput, String... files) throws Exception {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int status = invoke(out, List.of("-o", tmp.resolve("test.s").toString()), files);
		String text = out.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "[T] ");
		assertEquals(1, status, text);
		if (noOutput)
			assertFalse(Files.exists(tmp.resolve("test.s")), text);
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

	private static final String TWO =
		"component pss_top {\n"
		+ "    typedef bit[8] byte_t;\n"
		+ "    action sub_a { }\n"
		+ "    action root_a {\n"
		+ "        activity {\n"
		+ "            parallel {\n"
		+ "                do sub_a;\n"
		+ "                do sub_a;\n"
		+ "            }\n"
		+ "        }\n"
		+ "    }\n"
		+ "}\n";

	@Test
	void twoUnsupportedReportedTogether() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefbit[8]byte_t;'\n"
			+ "f0.pss:6:12: PSSGenVisitor.visitActivity_parallel_stmt(): Syntax is not yet supported: 'parallel{dosub_a;dosub_a;}'\n",
			run(TWO));
	}

	@Test
	void singleUnsupportedIsReportedByTheVisitorWithTheLineOfItsFinding() throws Exception {
		String text = run("component pss_top {\n    typedef bit[8] byte_t;\n    action root_a { }\n}\n");
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefbit[8]byte_t;'\n", text);
	}

	/** #50: default disable is supported, so it is no finding next to one that is. */
	@Test
	void defaultDisableIsNotReported() throws Exception {
		String text = run("component pss_top {\n    typedef bit[8] byte_t;\n    action root_a {\n        rand bit[8] v;\n"
			+ "        constraint default disable v;\n    }\n}\n");
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefbit[8]byte_t;'\n", text);
	}

	@Test
	void unsupportedAcrossFilesInFileOrder() throws Exception {
		String text = run("component pss_top {\n    action root_a {\n        activity { replicate (2) { do root_a; } }\n    }\n}\n",
			"extend component pss_top { }\n");
		assertTrue(text.startsWith("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\nf0.pss:3:19: PSSGenVisitor.visitActivity_replicate_stmt()"), text);
		assertTrue(text.contains("\nf1.pss:1:0: PSSGenVisitor.visitExtend_stmt(): "), text);
	}

	@Test
	void nestedConstructIsNotReportedSeparately() throws Exception {
		String text = run("component pss_top {\n    action sub_a { }\n    action root_a {\n        activity {\n"
			+ "            parallel { parallel { do sub_a; } }\n            replicate (2) { do sub_a; }\n        }\n    }\n}\n");
		assertTrue(text.startsWith("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"), text);
	}

	@Test
	void emptyActivityStatementIsNotReported() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:6:12: PSSGenVisitor.visitActivity_stmt(): Syntax is not yet supported: 'sub_ah;'\n"
			+ "f0.pss:8:12: PSSGenVisitor.visitActivity_parallel_stmt(): Syntax is not yet supported: 'parallel{dosub_a;;dosub_a;}'\n",
			run("component pss_top {\n    action sub_a { }\n    action root_a {\n        activity {\n"
				+ "            ;\n            sub_a h;\n            ;\n            parallel { do sub_a; ; do sub_a; }\n"
				+ "            if (true) ; else ;\n        }\n    }\n}\n"));
	}

	/** PSS 3.1 B.9 lists 'super;' among the activity statements; it keeps the message of its own method. */
	@Test
	void activitySuperStatementKeepsItsMethod() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:5:12: PSSGenVisitor.visitActivity_super_stmt(): Syntax is not yet supported: 'super;'\n"
			+ "f0.pss:6:12: PSSGenVisitor.visitActivity_parallel_stmt(): Syntax is not yet supported: 'parallel{dosub_a;}'\n",
			run("component pss_top {\n    action sub_a { }\n    action root_a {\n        activity {\n"
				+ "            super;\n            parallel { do sub_a; }\n        }\n    }\n}\n"));
	}

	@Test
	void inheritanceAndAbstractActionsReportedTogether() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:1:18: PSSGenVisitor.visitComponent_super_spec(): Syntax is not yet supported: ':base_c'\n"
			+ "f0.pss:2:4: PSSGenVisitor.visitAbstract_action_declaration(): Syntax is not yet supported: 'abstractactionbase_a{}'\n"
			+ "f0.pss:3:17: PSSGenVisitor.visitStruct_super_spec(): Syntax is not yet supported: ':base_s'\n",
			run("component pss_top : base_c {\n    abstract action base_a { }\n    buffer der_b : base_s { }\n"
				+ "    struct base_s { }\n    action root_a { }\n}\ncomponent base_c { }\n"));
	}

	@Test
	void eachInheritanceConstructAloneGetsTheLineOfItsFinding() throws Exception {
		String[][] cases = {
			{ "component base_c { }\ncomponent pss_top : base_c {\n    action root_a { }\n}\n", "2:18", "visitComponent_super_spec", ":base_c" },
			{ "component pss_top {\n    action base_a { }\n    action root_a : base_a { }\n}\n", "3:18", "visitAction_super_spec", ":base_a" },
			{ "component pss_top {\n    struct base_s { }\n    struct der_s : base_s { }\n    action root_a { }\n}\n",
				"3:17", "visitStruct_super_spec", ":base_s" },
			{ "component pss_top {\n    abstract action base_a { }\n    action root_a { }\n}\n",
				"2:4", "visitAbstract_action_declaration", "abstractactionbase_a{}" },
		};
		for (String[] c : cases) {
			assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:" + c[1] + ": PSSGenVisitor." + c[2]
				+ "(): Syntax is not yet supported: '" + c[3] + "'\n", run(c[0]));
		}
	}

	/** The PSS-ERROR of one PSS 3.1 finding; label carries its section, text is the construct as getText() gives it. */
	private static String lrm(String where, String label, String text) {
		return "[T] PSS-ERROR: [UNSUPPORTED] " + where + ": " + label + " is not yet supported: '" + text + "'\n";
	}

	/** One input per construct label of the scan: the label, the location of its first token and the text. */
	@Test
	void eachLrmConstructAloneIsReportedByTheScan() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    action root_a {\n        int x = 1.5;\n    }\n}\n",
				"f0.pss:3:16", "floating-point constant (PSS 3.1 Section 4.6.2)", "1.5" },
			{ "component sub_c { }\ncomponent pss_top {\n    sub_c s;\n    action root_a {\n        exec post_solve {\n"
				+ "            ref sub_c r = (ref sub_c) comp.s;\n        }\n    }\n}\n",
				"f0.pss:6:26", "cast to a reference type (PSS 3.1 Section 7.12.1)", "(refsub_c)comp.s" },
			{ "component pss_top {\n    struct s_t <monitor M> { }\n    action root_a { }\n}\n",
				"f0.pss:2:16", "type category monitor (PSS 3.1 Section 10.3.2)", "monitor" },
			{ "struct s_t <type T, numeric N> { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:20", "type category numeric (PSS 3.1 Section 10.3.2)", "numeric" },
			{ "component pss_top {\n    action a_t <bit[4] N> { }\n    action root_a { }\n}\n",
				"f0.pss:2:4", "template type declaration (PSS 3.1 Section 10.2)", "actiona_t<bit[4]N>{}" },
			{ "pure component c_t <struct T = s_t> { }\nstruct s_t { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:0", "template type declaration (PSS 3.1 Section 10.2)", "purecomponentc_t<structT=s_t>{}" },
			{ "package p {\n    annotation a_s <type T> { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "template type declaration (PSS 3.1 Section 10.2)", "annotationa_s<typeT>{}" },
			{ "package p {\n    struct s_t { }\n}\ncomponent pss_top {\n    action root_a {\n        p::s_t<> s;\n    }\n}\n",
				"f0.pss:6:11", "template type instantiation (PSS 3.1 Section 10.4)", "s_t<>" },
			{ "component pss_top {\n    action t_a { }\n    action root_a {\n        activity {\n            do t_a<1>;\n"
				+ "        }\n    }\n}\n",
				"f0.pss:5:15", "template type instantiation (PSS 3.1 Section 10.4)", "t_a<1>" },
			{ "component c_t {\n    static const int K = 2;\n}\ncomponent pss_top {\n    action root_a {\n        int y;\n"
				+ "        exec post_solve { y = c_t<2>::K; }\n    }\n}\n",
				"f0.pss:7:30", "template type instantiation (PSS 3.1 Section 10.4)", "c_t<2>" },
			{ "struct t_s { }\nfunction void g(t_s<3> s) { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:16", "template type instantiation (PSS 3.1 Section 10.4)", "t_s<3>" },
			{ "component sub_c { }\ncomponent pss_top {\n    sub_c s;\n    public instance list<ref sub_c> l;\n"
				+ "    action root_a { }\n}\n",
				"f0.pss:4:4", "instance-qualified component reference field (PSS 3.1 Section 9.1.5.3)", "publicinstancelist<refsub_c>l;" },
			{ "component pss_top {\n    action root_a {\n        rand int x;\n        dynamic constraint dc { x > 0; }\n    }\n}\n",
				"f0.pss:4:8", "dynamic constraint (PSS 3.1 Section 13.1.1)", "dynamicconstraintdc{x>0;}" },
			{ "struct s_t {\n    rand int x;\n    static constraint pos_c() { x > 0; }\n}\n"
				+ "component pss_top {\n    action root_a { }\n}\n",
				"f0.pss:3:4", "generic constraint (PSS 3.1 Section 13.1.2)", "staticconstraintpos_c(){x>0;}" },
			{ "constraint numeric max(numeric a, numeric b) (a < b) ? b : a;\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:0", "generic constraint (PSS 3.1 Section 13.1.2)", "constraintnumericmax(numerica,numericb)(a<b)?b:a;" },
			{ "component pss_top {\n    action root_a {\n        rand int x;\n        constraint c();\n    }\n}\n",
				"f0.pss:4:8", "generic constraint (PSS 3.1 Section 13.1.2)", "constraintc();" },
			{ "component pss_top {\n    action root_a {\n        rand int x;\n        constraint c() -x > 0;\n    }\n}\n",
				"f0.pss:4:8", "generic constraint (PSS 3.1 Section 13.1.2)", "constraintc()-x>0;" },
			{ "component pss_top {\n    action root_a {\n        rand int x;\n        constraint { soft x > 1; x < 9; }\n    }\n}\n",
				"f0.pss:4:21", "soft constraint (PSS 3.1 Section 13.1.12)", "softx>1;" },
			{ "component pss_top {\n    action sub_a { rand int x; }\n    action root_a {\n"
				+ "        activity { do sub_a with { soft x > 2; } }\n    }\n}\n",
				"f0.pss:4:35", "soft constraint (PSS 3.1 Section 13.1.12)", "softx>2;" },
			{ "component pss_top {\n    function void f() { }\n    export target function f;\n    action root_a { }\n}\n",
				"f0.pss:3:4", "exported function (PSS 3.1 Section 20.4.2)", "exporttargetfunctionf;" },
			{ "component pss_top {\n    action a { }\n    action root_a {\n        activity {\n            L: atomic { do a; }\n"
				+ "        }\n    }\n}\n",
				"f0.pss:5:15", "atomic block (PSS 3.1 Section 11.3.7)", "atomic{doa;}" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        constraint { dist x in [0..3 := 1]; }\n"
				+ "    }\n}\n",
				"f0.pss:4:21", "dist directive (PSS 3.1 Section 13.1.13)", "distxin[0..3:=1];" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        constraint dist x in [0, 1];\n    }\n}\n",
				"f0.pss:4:19", "dist directive (PSS 3.1 Section 13.1.13)", "distxin[0,1];" },
			{ "component pss_top {\n    action a { }\n    monitor m { activity { do a; } }\n    action root_a { }\n}\n",
				"f0.pss:3:4", "monitor declaration (PSS 3.1 Section 16.1)", "monitorm{activity{doa;}}" },
			{ "package p {\n    abstract monitor m { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "abstract monitor declaration (PSS 3.1 Section 16.1)", "abstractmonitorm{}" },
			{ "component pss_top {\n    action a { }\n    cover { activity { do a; } }\n    action root_a { }\n}\n",
				"f0.pss:3:4", "cover statement (PSS 3.1 Section 16.1)", "cover{activity{doa;}}" },
			{ "component pss_top {\n    action root_a {\n        int x;\n        exec pre_body { x = 1; }\n    }\n}\n",
				"f0.pss:4:8", "exec pre_body (PSS 3.1 Section 20.1.2)", "execpre_body{x=1;}" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        exec post_solve { randomize x; }\n    }\n}\n",
				"f0.pss:4:26", "randomize statement (PSS 3.1 Section 20.7.12)", "randomizex;" },
			{ "component pss_top {\n    action root_a {\n        exec body { yield; }\n    }\n}\n",
				"f0.pss:3:20", "yield statement (PSS 3.1 Section 20.7.13)", "yield;" },
			{ "package p {\n    enum e : int { A }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "enum base type (PSS 3.1 Section 7.5.1)", "enume:int{A}" },
			{ "buffer b_t { }\ncomponent c_t {\n    action a { input b_t i; }\n}\ncomponent pss_top {\n    c_t cs[2];\n"
				+ "    bind p cs[0].a.i[1, 2];\n    action root_a { }\n}\n",
				"f0.pss:7:11", "range in a bind path (PSS 3.1 Section 12.3.1)", "cs[0].a.i[1,2]" },
			{ "component c_t { }\ncomponent pss_top {\n    c_t cs[2];\n    bind p { cs[0][1].*, cs[0].* };\n"
				+ "    action root_a { }\n}\n",
				"f0.pss:4:13", "more than one index on a bind path element (PSS 3.1 Section 12.3.1)", "cs[0][1].*" },
			{ "compile if (1) { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:0", "compile if in a package (PSS 3.1 Section 19.2)", "compileif(1){}" },
			{ "component pss_top {\n    action root_a {\n        compile if (1) { } else { }\n    }\n}\n",
				"f0.pss:3:8", "compile if in an action (PSS 3.1 Section 19.2)", "compileif(1){}else{}" },
			{ "component pss_top {\n    compile if (1) { }\n    action root_a { }\n}\n",
				"f0.pss:2:4", "compile if in a component (PSS 3.1 Section 19.2)", "compileif(1){}" },
			{ "component pss_top {\n    struct s { compile if (1) { } }\n    action root_a { }\n}\n",
				"f0.pss:2:15", "compile if in a struct (PSS 3.1 Section 19.2)", "compileif(1){}" },
			{ "function void f() {\n    compile if (1) { } else { ; }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "compile if in a procedural block (PSS 3.1 Section 19.2)", "compileif(1){}else{;}" },
			{ "component pss_top {\n    action root_a {\n        rand int x;\n        constraint c { compile if (1) { x > 0; } }\n"
				+ "    }\n}\n",
				"f0.pss:4:23", "compile if in a constraint (PSS 3.1 Section 19.2)", "compileif(1){x>0;}" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n"
				+ "        covergroup { compile if (1) { cx : coverpoint x; } } cg;\n    }\n}\n",
				"f0.pss:4:21", "compile if in a covergroup (PSS 3.1 Section 19.2)", "compileif(1){cx:coverpointx;}" },
			{ "annotation a_s {\n    @a_s\n    compile if (1) { int x; } else { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:3:4", "compile if in an annotation (PSS 3.1 Section 19.2)", "compileif(1){intx;}else{}" },
			{ "package p {\n    pure static function int f() { return 1; }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "static function (PSS 3.1 Section 20.2)", "purestaticfunctionintf(){return1;}" },
			{ "component pss_top {\n    solve static function int f();\n    action root_a { }\n}\n",
				"f0.pss:2:4", "static function (PSS 3.1 Section 20.2)", "solvestaticfunctionintf();" },
			{ "component pss_top {\n    import target C static function int f();\n    action root_a { }\n}\n",
				"f0.pss:2:4", "static function (PSS 3.1 Section 20.2)", "importtargetCstaticfunctionintf();" },
			{ "component pss_top {\n    target ASM static function void f() = \"nop\";\n    action root_a { }\n}\n",
				"f0.pss:2:4", "static function (PSS 3.1 Section 20.2)", "targetASMstaticfunctionvoidf()=\"nop\";" },
			{ "package p {\n    solve function int f();\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "platform qualifier on a function declaration (PSS 3.1 Section 20.2.1.3)", "solvefunctionintf();" },
			{ "function void f(numeric ... n) { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:16", "type category numeric (PSS 3.1 Section 20.2.5)", "numeric" },
			{ "function void f(ref monitor m) { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:1:20", "type category monitor (PSS 3.1 Section 10.3.2)", "monitor" },
			{ "component pss_top {\n    action root_a {\n        exec body ASM = \"\"\"nop\n{% if (1 > 0) %}  nop\n{%%}\"\"\";\n"
				+ "    }\n}\n",
				"f0.pss:4:0", "control-flow directive (PSS 3.1 Section 4.7.1.2)", "{% if (1 > 0) %}" },
			{ "component pss_top {\n    action root_a {\n        string s = \"\"\"{{{%%}\"\"\";\n    }\n}\n",
				"f0.pss:3:24", "control-flow directive (PSS 3.1 Section 4.7.1.2)", "{%%}" },
			{ "component pss_top {\n    action root_a {\n        exec body C = \"\"\"{% repeat (2)\"\"\";\n    }\n}\n",
				"f0.pss:3:25", "control-flow directive (PSS 3.1 Section 4.7.1.2)", "{% repeat (2)" },
			{ "component pss_top {\n    static const int C1 = 2;\n    static const string C2 = \"\"\"C1={{ C1 }}\"\"\";\n"
				+ "    action root_a { }\n}\n",
				"f0.pss:3:35", "special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1)", "{{ C1 }}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        string v;\n"
				+ "        exec post_solve { v = \"\"\"\n  {{{a}}}\"\"\"; }\n    }\n}\n",
				"f0.pss:6:3", "special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1)", "{{a}}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        exec body ASM = \"\"\"li a0, {{a}}\n  li a1, {{a + 1}}\"\"\";\n"
				+ "    }\n}\n",
				"f0.pss:5:9", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{a + 1}}" },
			{ "component pss_top {\n    action root_a {\n        exec body ASM = \"\"\"x={{}} {#}\"\"\";\n    }\n}\n",
				"f0.pss:3:29", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{}}" },
			{ "component pss_top {\n    action root_a {\n        bit[8] x;\n        exec body ASM = \"\"\"li a1, {{x[3:0]}}\"\"\";\n    }\n}\n",
				"f0.pss:4:34", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{x[3:0]}}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        exec body ASM = \"\"\"{{\"%x\" % a\n}}\"\"\";\n    }\n}\n",
				"f0.pss:4:27", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{\"%x\" % a" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        exec body ASM = \"\"\"# {{ open\n  li a0, {{a + 1}}\"\"\";\n"
				+ "    }\n}\n",
				"f0.pss:5:9", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{a + 1}}" },
			{ "component pss_top {\n    action root_a {\n        exec body C = \"\"\"int m[2][2] = {{1, 2}, {3, 4}};\"\"\";\n    }\n}\n",
				"f0.pss:3:39", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{1, 2}, {3, 4}}" },
			{ "component pss_top {\n    action root_a {\n        exec body C = \"\"\"int m[1][1] = {{ 0 }};\"\"\";\n    }\n}\n",
				"f0.pss:3:39", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{ 0 }}" },
			{ "component pss_top {\n    action root_a {\n        exec body C = \"\"\"int m[1][1] = {{0}};\"\"\";\n    }\n}\n",
				"f0.pss:3:39", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{0}}" },
			{ "component pss_top {\n    compile assert(1 > 0, \"\"\"msg {{ {#c#} {% if (1) %} }}\"\"\");\n    action root_a { }\n}\n",
				"f0.pss:2:42", "control-flow directive (PSS 3.1 Section 4.7.1.2)", "{% if (1) %}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        exec body ASM = \"\"\"{# {{a + 1}} #} {#} {% x %}\n  li a0, {{a + 1}}\"\"\";\n"
				+ "    }\n}\n",
				"f0.pss:5:9", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{a + 1}}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        exec body ASM = \"\"\"{{ a {# f #} }} {{a {# }} #} {{a{#}}\n  li a0, {{a + 1}}\"\"\";\n"
				+ "    }\n}\n",
				"f0.pss:5:9", "mustache expression (PSS 3.1 Section 4.7.1.1)", "{{a + 1}}" },
			{ "component pss_top {\n    action root_a {\n        int a;\n        string v;\n"
				+ "        exec post_solve { v = \"\"\"{{ {#c#} }}\n  {{a}}\"\"\"; }\n    }\n}\n",
				"f0.pss:6:2", "special element in a triple-quoted string expression (PSS 3.1 Section 4.7.1)", "{{a}}" },
			{ "struct s_t {\n    rand bit[4] a[2][3];\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:16", "multidimensional array (PSS 3.1 Section 7.9.2)", "a[2][3]" },
			{ "function void f() {\n    int v = 1, m[2][2][2];\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:15", "multidimensional array (PSS 3.1 Section 7.9.2)", "m[2][2][2]" },
			{ "component pss_top {\n    action A { }\n    action root_a {\n        A a1[2], a2[2][2];\n    }\n}\n",
				"f0.pss:4:17", "multidimensional array (PSS 3.1 Section 7.9.2)", "a2[2][2]" },
			{ "stream s_t { }\ncomponent pss_top {\n    action root_a {\n        input s_t i, j[2][2];\n    }\n}\n",
				"f0.pss:4:8", "flow object reference array (PSS 3.1 Section 9.3.4)", "inputs_ti,j[2][2];" },
			{ "resource r_t { }\ncomponent pss_top {\n    action root_a {\n        share r_t r;\n    }\n}\n",
				"f0.pss:4:8", "resource claim (PSS 3.1 Section 9.4.2)", "sharer_tr;" },
			{ "component pss_top {\n    action root_a {\n        int n;\n        exec run_start { n = 1; }\n    }\n}\n",
				"f0.pss:4:8", "exec run_start (PSS 3.1 Section 20.1.2)", "execrun_start{n=1;}" },
			{ "component pss_top {\n    exec run_end C = \"done();\";\n    action root_a { }\n}\n",
				"f0.pss:2:4", "exec run_end (PSS 3.1 Section 20.1.2)", "execrun_endC=\"done();\";" },
			{ "resource r_t {\n    exec header C = \"#include <r.h>\";\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "exec header in a struct or flow/resource object type (PSS 3.1 Section 20.1.2)",
				"execheaderC=\"#include <r.h>\";" },
			{ "component pss_top {\n    struct s_t {\n        int n;\n        exec post_solve { n = 1; }\n    }\n"
				+ "    action root_a { }\n}\n",
				"f0.pss:4:8", "exec post_solve in a struct or flow/resource object type (PSS 3.1 Section 20.1.2)",
				"execpost_solve{n=1;}" },
			{ "component pss_top {\n    @a exec header C = \"nop\";\n    action root_a { }\n}\n",
				"f0.pss:2:7", "target exec block in a component (PSS 3.1 Section 20.1.2)", "execheaderC=\"nop\";" },
			{ "component pss_top {\n    exec file \"a.txt\" = \"a\";\n    action root_a { }\n}\n",
				"f0.pss:2:4", "exec file (PSS 3.1 Section 20.5.2)", "execfile\"a.txt\"=\"a\";" },
			{ "struct t_s { }\ncomponent pss_top {\n    action root_a {\n        exec declaration C = t_s : \"int x;\";\n"
				+ "    }\n}\n",
				"f0.pss:4:29", "exec block tag (PSS 3.1 Section 20.5.4)", "t_s" },
			{ "component pss_top {\n    function void f();\n    target C function void f() = \"f();\";\n"
				+ "    action root_a { }\n}\n",
				"f0.pss:3:4", "target-template function (PSS 3.1 Section 20.6)", "targetCfunctionvoidf()=\"f();\";" },
			{ "component pss_top {\n    action root_a {\n        exec pre_solve {\n            { super; }\n        }\n    }\n}\n",
				"f0.pss:4:14", "super statement (PSS 3.1 Section 20.1.4.2)", "super;" },
		};
		for (String[] c : cases) {
			assertEquals(lrm(c[1], c[2], c[3]), run(c[0]), c[0]);
		}
	}

	/**
	 * A component instance array is named apart, also when its component type is declared
	 * in another file or in a package.
	 */
	@Test
	void multidimensionalComponentArrayAcrossFiles() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:2:10: multidimensional component instance array (PSS 3.1 Section 9.1.4) is not yet supported: 's[2][2]'\n"
			+ "f0.pss:3:13: multidimensional component instance array (PSS 3.1 Section 9.1.4) is not yet supported: 'q[1][2]'\n",
			run("component pss_top {\n    sub_c s[2][2];\n    p::pkg_c q[1][2];\n    action root_a { }\n}\n",
				"component sub_c { }\npackage p {\n    component pkg_c { }\n}\n"));
	}

	/**
	 * An exec block of a kind that PSS 3.1 Section 20.1.2 does not allow in a component or
	 * in a struct or flow/resource object type is rejected by the type, in the form that
	 * the kind may take (Sections 20.1.2 and 20.5).
	 */
	@Test
	void execKindNotAllowedInTheTypeIsRejectedByTheType() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    exec body C = \"nop\";\n    action root_a { }\n}\n",
				"body is only valid in action" },
			{ "component pss_top {\n    exec post_solve { }\n    action root_a { }\n}\n",
				"post_solve is only valid in action" },
			{ "struct s_t {\n    exec body { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"body is only valid in action" },
			{ "buffer b_t {\n    exec init_up { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"init_up is only valid in component" },
		};
		for (String[] c : cases) {
			assertEquals("[T] PSS-ERROR: [ACTION] " + c[1] + "\n", run(c[0]), c[0]);
		}
	}

	/**
	 * A target template of a solve exec kind is an error in every type, also where the kind
	 * is valid (PSS 3.1 Section 20.5); the scan gives it no label.
	 */
	@Test
	void targetTemplateOfASolveExecKindIsAnError() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    exec init_down C = \"nop\";\n    action root_a { }\n}\n", "f0.pss:2:4", "init_down" },
			{ "component pss_top {\n    exec init_up C = \"nop\";\n    action root_a { }\n}\n", "f0.pss:2:4", "init_up" },
			{ "component pss_top {\n    exec post_solve C = \"nop\";\n    action root_a { }\n}\n", "f0.pss:2:4", "post_solve" },
			{ "buffer b_t {\n    exec init_up C = \"nop\";\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "init_up" },
			{ "struct s_t {\n    exec pre_solve C = \"nop\";\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "pre_solve" },
			{ "component pss_top {\n    action root_a {\n        exec pre_body C = \"nop\";\n    }\n}\n", "f0.pss:3:8", "pre_body" },
			{ "component pss_top {\n    action root_a {\n        exec post_solve C = \"nop\";\n    }\n}\n", "f0.pss:3:8",
				"post_solve" },
		};
		for (String[] c : cases) {
			assertEquals("[T] PSS-ERROR: [PSS 3.1 Section 20.5] " + c[1] + ": A target-template exec block shall be of a "
				+ "target exec kind (body, run_start, run_end, header, declaration): 'exec" + c[2] + "C=\"nop\";'\n",
				run(c[0]), c[0]);
		}
	}

	/**
	 * A procedural exec header or declaration block is an error in every type: PSS 3.1
	 * Section 20.1.2 allows these kinds only as target templates; the scan gives it no
	 * label.
	 */
	@Test
	void proceduralHeaderOrDeclarationIsAnError() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    exec header { }\n    action root_a { }\n}\n", "f0.pss:2:4", "header" },
			{ "component pss_top {\n    action root_a {\n        exec declaration { }\n    }\n}\n", "f0.pss:3:8",
				"declaration" },
			{ "resource r_t {\n    exec header { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n", "f0.pss:2:4",
				"header" },
		};
		for (String[] c : cases) {
			assertEquals("[T] PSS-ERROR: [PSS 3.1 Section 20.1.2] " + c[1] + ": exec header and declaration blocks shall "
				+ "only be specified as target code templates: 'exec" + c[2] + "{}'\n", run(c[0]), c[0]);
		}
	}

	/**
	 * A procedural exec body of an action is reported by the visitor once its statements
	 * are visited; a construct the scan reports in it is reported on its own.
	 */
	@Test
	void proceduralExecBodyIsReportedByTheVisitor() throws Exception {
		assertEquals(lrm("f0.pss:4:8", "procedural exec body (PSS 3.1 Section 20.1.2)", "execbody{n=1;}"),
			run("component pss_top {\n    action root_a {\n        int n;\n        exec body { n = 1; }\n    }\n}\n"));
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:2:4: PSSGenVisitor.visitTypedef_declaration(): Syntax is not yet supported: 'typedefintint_t;'\n"
			+ "f0.pss:4:20: randomize statement (PSS 3.1 Section 20.7.12) is not yet supported: 'randomizen;'\n",
			run("component pss_top {\n    typedef int int_t;\n    action root_a {\n        exec body { randomize n; }\n"
				+ "        rand int n;\n    }\n}\n"));
	}

	/** A super statement in a function body is an error of PSS 3.1 Section 20.1.4.2, also in a nested block. */
	@Test
	void superInAFunctionBodyIsAnError() throws Exception {
		assertEquals("[T] PSS-ERROR: [PSS 3.1 Section 20.1.4.2] f0.pss:3:21: The \"super;\" statement shall not be allowed "
			+ "in function bodies: 'super;'\n",
			run("component pss_top {\n    function void f(int x) {\n        if (x > 0) { super; }\n    }\n"
				+ "    action root_a { }\n}\n"));
	}

	/**
	 * An action handle array traversed as a whole, through a foreach iterator or by
	 * element is reported when the traversal is evaluated, and so is an index on a handle
	 * that is no array; a handle that is no array is traversed, and a traversal in a
	 * branch that is not taken stops nothing.
	 */
	@Test
	void handleArrayTraversalIsReportedWhenEvaluated() throws Exception {
		assertEquals(lrm("f0.pss:5:22", "action handle array traversal (PSS 3.1 Section 11.3.2)", "hs;"),
			run("component pss_top {\n    action A { }\n    action root_a {\n        A h, hs[2];\n"
				+ "        activity { h; hs; }\n    }\n}\n"));
		assertEquals(lrm("f0.pss:5:38", "action handle array traversal (PSS 3.1 Section 11.3.2)", "ewith{x>0;}"),
			run("component pss_top {\n    action A { rand int x; }\n    action root_a {\n        A hs[2];\n"
				+ "        activity { foreach (e : hs) { e with { x > 0; }; } }\n    }\n}\n"));
		assertEquals(lrm("f0.pss:5:19", "action handle array traversal (PSS 3.1 Section 11.3.2)", "hs[1]with{x>0;}"),
			run("component pss_top {\n    action A { rand int x; }\n    action root_a {\n        A hs[2];\n"
				+ "        activity { hs[1] with { x > 0; }; }\n    }\n}\n"));
		assertEquals(lrm("f0.pss:5:19", "action handle array traversal (PSS 3.1 Section 11.3.2)", "h[1];"),
			run("component pss_top {\n    action A { }\n    action root_a {\n        A h;\n"
				+ "        activity { h[1]; }\n    }\n}\n"));
		assertEquals(lrm("f0.pss:6:12", "action handle array traversal (PSS 3.1 Section 11.3.2)", "h[1]{.x=1};"),
			run("component pss_top {\n    action A { int x; }\n    action root_a {\n        A h[2];\n"
				+ "        activity {\n            h[1] {.x = 1};\n        }\n    }\n}\n"));
		assertEquals("v=4\n",
			generate("component pss_top {\n    action A {\n        rand bit[8] v;\n"
				+ "        exec body ASM = \"\"\"v={{v}}\"\"\";\n    }\n    action root_a {\n        rand bool t;\n"
				+ "        constraint t == false;\n        A hs[3];\n        A h;\n"
				+ "        activity {\n            if (t) { hs[1] with { v == 11; }; }\n            h with { v == 4; };\n"
				+ "        }\n    }\n}\n"));
	}

	/** An action initializer list is no finding: the traversed action gets its value. */
	@Test
	void actionInitializerListIsNoFinding() throws Exception {
		assertEquals("x=5 y=1\n",
			generate("component pss_top {\n    action A {\n        int x;\n        rand bit[4] y;\n"
				+ "        exec body ASM = \"\"\"x={{x}} y={{y}}\"\"\";\n    }\n    action root_a {\n"
				+ "        activity {\n            do A {.x = 5} with { y == 1; };\n        }\n    }\n}\n"));
	}

	/**
	 * PSS 3.1 Section 4.7.1.3: an embedded comment and the special elements in it are
	 * left out of a triple-quoted string; a '{#}' comment ends before the new line, CR
	 * included, and a '{# ... #}' one with the first '#}'; a comment opens at the last
	 * brace of a run, and the braces around it stay text in their pieces.
	 */
	@Test
	void embeddedCommentsSplitTheText() {
		assertEquals(List.of("a", "c"), PSSUnsupportedScan.uncommentedPieces(tq("a{#b#}c")));
		assertEquals(List.of("x ", "\n", "\ny"), PSSUnsupportedScan.uncommentedPieces(tq("x {#} {{z}}\n{#}\ny")));
		assertEquals(List.of("ab", "\nc"), PSSUnsupportedScan.uncommentedPieces(tq("ab{#}c\nc")));
		assertEquals(List.of("a", "\r\nb"), PSSUnsupportedScan.uncommentedPieces(tq("a{#} c\r\nb")));
		assertEquals(List.of("", " b #}"), PSSUnsupportedScan.uncommentedPieces(tq("{# a {#} b #}")));
		assertEquals(List.of("", ""), PSSUnsupportedScan.uncommentedPieces(tq("{##}")));
		assertEquals(List.of("{", "{x}}"), PSSUnsupportedScan.uncommentedPieces(tq("{{#c#}{x}}")));
		assertEquals(List.of("a"), PSSUnsupportedScan.uncommentedPieces(tq("a{# no end")));
		assertEquals(List.of("no comment {{x}}"), PSSUnsupportedScan.uncommentedPieces(tq("no comment {{x}}")));
	}

	/** The triple-quoted string with text between its quotes. */
	private static String tq(String text) {
		return "\"\"\"" + text + "\"\"\"";
	}

	/**
	 * A single PSS 3.1 finding stops the run before the visitor runs: here the visitor
	 * would first reach the chandle field, which it rejects on its own, and stop there.
	 */
	@Test
	void singleLrmFindingStopsBeforeTheVisitor() throws Exception {
		assertEquals(lrm("f0.pss:4:20", "yield statement (PSS 3.1 Section 20.7.13)", "yield;"),
			run("component pss_top {\n    action root_a {\n        chandle h;\n        exec body { yield; }\n    }\n}\n"));
	}

	@Test
	void lrmAndOtherConstructsReportedTogetherInFileOrder() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:2:4: yield statement (PSS 3.1 Section 20.7.13) is not yet supported: 'yield;'\n"
			+ "f0.pss:4:0: abstract monitor declaration (PSS 3.1 Section 16.1) is not yet supported: 'abstractmonitorm{}'\n"
			+ "f1.pss:1:0: PSSGenVisitor.visitExtend_stmt(): Syntax is not yet supported: 'extendmonitorm{}'\n",
			run("function void f() {\n    yield;\n}\nabstract monitor m { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"extend monitor m { }\n"));
	}

	/** The monitor activity statements of PSS 3.1 Section 16.3 parse; the scan reports the monitor only. */
	@Test
	void monitorActivityStatementsAreReportedWithTheMonitor() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:4:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: 'monitorsub_m{activity{doa;}}'\n"
			+ "f0.pss:5:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: 'monitorm{bh,h2;sub_ms;"
			+ "staticconstintK=1;activity{concat{doa;eventuallyh;}overlap{doa;dob;}L:schedule{}"
			+ "select{eventually{}sequence{h2;}}eventuallydoa;;M:dosub_m;s;constrainth.n==1;}constraintc{h.n>0;}}'\n"
			+ "f0.pss:22:4: cover statement (PSS 3.1 Section 16.1) is not yet supported: 'c1:coverm;'\n",
			run("component pss_top {\n    action a { }\n    action b { rand int n; }\n"
				+ "    monitor sub_m { activity { do a; } }\n"
				+ "    monitor m {\n        b h, h2;\n        sub_m s;\n        static const int K = 1;\n"
				+ "        activity {\n            concat { do a; eventually h; }\n            overlap { do a; do b; }\n"
				+ "            L: schedule { }\n            select { eventually { } sequence { h2; } }\n"
				+ "            eventually do a;;\n            M: do sub_m;\n            s;\n"
				+ "            constraint h.n == 1;\n        }\n        constraint c { h.n > 0; }\n    }\n"
				+ "    action root_a { }\n    c1: cover m;\n}\n"));
	}

	@Test
	void constructInsideAMonitorIsNotReportedSeparately() throws Exception {
		assertEquals(lrm("f0.pss:3:4", "monitor declaration (PSS 3.1 Section 16.1)",
			"monitorm{staticconstintK=1.5;activity{doa;}}"),
			run("component pss_top {\n    action a { }\n    monitor m { static const int K = 1.5; activity { do a; } }\n"
				+ "    action root_a { }\n}\n"));
	}

	/**
	 * A traversal in a monitor activity takes the in-line constraint of PSS 3.1 Sections
	 * 16.3.1 and 16.3.9, 'with' monitor_constraint_set without a trailing ';', and also
	 * with a ';' after it.
	 */
	@Test
	void monitorTraversalInlineConstraintsParse() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:3:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: "
			+ "'monitorm1{rdr;activity{rwithlock_mode==1;}}'\n"
			+ "f0.pss:4:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: "
			+ "'monitorm2{activity{dordwith{lock_mode==1;}}}'\n"
			+ "f0.pss:5:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: "
			+ "'monitorm3{m1s;activity{swith{r.lock_mode==1;};L:dom2with{}s;}}'\n",
			run("component pss_top {\n    action rd { rand int lock_mode; }\n"
				+ "    monitor m1 { rd r; activity { r with lock_mode == 1; } }\n"
				+ "    monitor m2 { activity { do rd with { lock_mode == 1; } } }\n"
				+ "    monitor m3 { m1 s; activity { s with { r.lock_mode == 1; }; L: do m2 with { } s; } }\n"
				+ "    action root_a { }\n}\n"));
	}

	/** A compile if in a construct that is rejected as a whole is reported with that construct only. */
	@Test
	void compileIfInARejectedConstructIsNotReportedSeparately() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:2:4: PSSGenVisitor.visitCovergroup_declaration(): Syntax is not yet supported: 'covergroupcg(intx){compileif(1){}}'\n"
			+ "f0.pss:5:4: PSSGenVisitor.visitOverride_declaration(): Syntax is not yet supported: 'override{compileif(1){}}'\n"
			+ "f0.pss:8:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: 'monitorm{compileif(1){}}'\n",
			run("component pss_top {\n    covergroup cg (int x) {\n        compile if (1) { }\n    }\n    override {\n"
				+ "        compile if (1) { }\n    }\n    monitor m {\n        compile if (1) { }\n    }\n    action root_a { }\n}\n"));
	}

	/**
	 * An annotation in a construct that is rejected as a whole is reported with that
	 * construct only; an annotated statement is reported as the statement.
	 */
	@Test
	void annotationInARejectedConstructIsNotReportedSeparately() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 4 unsupported constructs:\n"
			+ "f0.pss:4:4: PSSGenVisitor.visitCovergroup_declaration(): Syntax is not yet supported: 'covergroupcg(intx){@a_s;@a_scx:coverpointx;}'\n"
			+ "f0.pss:5:4: PSSGenVisitor.visitOverride_declaration(): Syntax is not yet supported: 'override{@a_s{.n=1}typesub_awithsub_a;}'\n"
			+ "f0.pss:6:4: monitor declaration (PSS 3.1 Section 16.1) is not yet supported: "
			+ "'monitorm{@a_ssub_ah;activity{@a_sh;}constraint{@a_sh.n>0;}}'\n"
			+ "f0.pss:9:17: PSSGenVisitor.visitActivity_stmt(): Syntax is not yet supported: 'sub_ah;'\n",
			run("annotation a_s { int n; }\ncomponent pss_top {\n    action sub_a { rand int n; }\n"
				+ "    covergroup cg (int x) { @a_s; @a_s cx : coverpoint x; }\n"
				+ "    override { @a_s {.n = 1} type sub_a with sub_a; }\n"
				+ "    monitor m { @a_s sub_a h; activity { @a_s h; } constraint { @a_s h.n > 0; } }\n"
				+ "    action root_a {\n        activity {\n            @a_s sub_a h;\n        }\n    }\n}\n"));
	}

	/** An override action needs a base component, whose base type is reported with it. */
	@Test
	void overrideActionIsReportedWithItsBaseComponent() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 2 unsupported constructs:\n"
			+ "f0.pss:2:18: PSSGenVisitor.visitComponent_super_spec(): Syntax is not yet supported: ':base_c'\n"
			+ "f0.pss:3:4: override action declaration (PSS 3.1 Section 9.2.2) is not yet supported: 'overrideactionbase_a{}'\n",
			run("component base_c { action base_a { } }\ncomponent pss_top : base_c {\n    override action base_a { }\n"
				+ "    action root_a { }\n}\n"));
	}

	/** An override block alone is reported by the visitor; an override action is a component item only. */
	@Test
	void overrideBlockAndOverrideActionInAPackage() throws Exception {
		String text = run("component pss_top {\n    action root_a { }\n    override { type root_a with root_a; }\n}\n");
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] f0.pss:3:4: PSSGenVisitor.visitOverride_declaration(): Syntax is not yet supported: "
			+ "'override{typeroot_awithroot_a;}'\n", text);
		text = run("package p {\n    override action a_t { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n");
		assertTrue(text.startsWith("[T] PSS-ERROR: [SYNTAX] f0.pss:2:4 : "), text);
	}

	/**
	 * A constraint declared with a name and no parameter list is a fixed constraint and
	 * always holds (PSS 3.1 Section 13.1.1); the collection types are no template type
	 * instantiations; a struct field named uid is an ordinary field.
	 */
	@Test
	void fixedConstraintsCollectionsAndAFieldNamedUid() throws Exception {
		assertEquals("x=3 n=2 u=7\n",
			generate("struct s_t { int uid = 7; }\ncomponent pss_top {\n    action root_a {\n        rand bit[4] x;\n"
				+ "        constraint c { x == 3; }\n        list<int> l = {1, 2};\n        array<int, 2> a;\n"
				+ "        map<int, int> m;\n        set<int> st;\n        s_t s;\n        int n;\n        int u;\n"
				+ "        exec post_solve { n = l.size(); u = s.uid; }\n"
				+ "        exec body ASM = \"\"\"x={{x}} n={{n}} u={{u}}\"\"\";\n    }\n}\n"));
	}

	/**
	 * A field named uid of a component or an action is a user field, not the built-in
	 * attribute of PSS 3.1 Section 9, and is read as any other field.
	 */
	@Test
	void componentAndActionFieldsNamedUid() throws Exception {
		assertEquals("k=3\nu=4\nu=4\n",
			generate("component pss_top {\n    bit[8] uid = 3;\n    action sub_a {\n        rand bit[8] uid;\n"
				+ "        constraint uid == 4;\n        exec body ASM = \"\"\"u={{uid}}\"\"\";\n    }\n"
				+ "    action root_a {\n        sub_a h;\n        bit[32] k;\n"
				+ "        activity {\n            do show_a {.k = this.k};\n            h;\n            if (h.uid == 4) { h; }\n        }\n"
				+ "        exec post_solve { k = comp.uid; }\n    }\n"
				+ "    action show_a {\n        bit[32] k;\n        exec body ASM = \"\"\"k={{k}}\"\"\";\n    }\n}\n"));
	}

	/**
	 * Whether a name uid is the built-in attribute of PSS 3.1 Section 9 depends on what it
	 * applies to, so it is reported when the path is evaluated, with the location of the
	 * path.
	 */
	@Test
	void uidIsReportedWhenEvaluated() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    action root_a {\n        bit[32] id;\n        exec post_solve { id = comp.uid; }\n"
				+ "    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:4:31: built-in attribute uid (PSS 3.1 Section 9) is not yet supported: 'comp.uid'\n" },
			{ "component pss_top {\n    action sub_a { }\n    action root_a {\n        sub_a h;\n"
				+ "        activity {\n            h;\n            if (h.uid == 0) { h; }\n        }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:7:16: built-in attribute uid (PSS 3.1 Section 9) is not yet supported: 'h.uid'\n" },
			{ "struct s_t { int w; }\ncomponent pss_top {\n    action root_a {\n        s_t s;\n        int k;\n"
				+ "        exec post_solve { k = s.uid; }\n    }\n}\n",
				"[T] PSS-ERROR: [PSSMemberPathElemExpression] f0.pss:6:30: s.uid is not defined.\n" },
			{ "component pss_top {\n    action root_a {\n        bit[32] id;\n        exec post_solve { id = this.uid; }\n"
				+ "    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:4:31: built-in attribute uid (PSS 3.1 Section 9) is not yet supported: 'this.uid'\n" },
			{ "component pss_top {\n    buffer buf_s { }\n    action prod_a {\n        output buf_s o;\n        bit[32] k;\n"
				+ "        exec post_solve { k = o.uid; }\n    }\n    action cons_a {\n        input buf_s i;\n    }\n"
				+ "    action root_a {\n        activity {\n            do prod_a;\n            do cons_a;\n        }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:6:30: built-in attribute uid (PSS 3.1 Section 9) is not yet supported: 'o.uid'\n" },
			// The handle holds its declared field uid only once it is traversed.
			{ "component pss_top {\n    action sub_a {\n        rand bit[8] uid;\n    }\n    action root_a {\n"
				+ "        sub_a h;\n        bit[32] k;\n        activity {\n            h;\n        }\n"
				+ "        exec post_solve { k = h.uid; }\n    }\n}\n",
				"[T] PSS-ERROR: [PSSMemberPathElemExpression] f0.pss:11:30: h.uid is not defined.\n" },
		};
		for (String[] c : cases) {
			assertEquals(c[1], run(c[0]), c[0]);
		}
	}

	/**
	 * Whether a slice '[a..b]' or a method call is a construct of PSS 3.1 that PSSGen does
	 * not implement depends on the type it applies to, so these are reported when the path
	 * is evaluated, with the location of the path.
	 */
	@Test
	void slicesAndCollectionMethodsAreReportedWhenEvaluated() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    action root_a {\n        list<int> l = {1, 2, 3};\n        rand int x;\n"
				+ "        constraint x in l[..1];\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:24: array slice (PSS 3.1 Section 8.5.9) is not yet supported: 'l[..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        int arr[3] = {1, 2, 3};\n        bool b;\n"
				+ "        exec post_solve { b = 3 in arr[1..2] && true; }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:35: array slice (PSS 3.1 Section 8.5.9) is not yet supported: 'arr[1..2]'\n" },
			{ "component pss_top {\n    action root_a {\n        int arr[3] = {1, 2, 3};\n        bool b;\n"
				+ "        exec post_solve { b = 3 in arr[1..2] + 1; }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:5:35: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'arr[1..2]'\n" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] arr[4];\n        constraint unique { arr[0..1] };\n"
				+ "    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:4:28: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'arr[0..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        list<string> l = {\"abc\"};\n        string t;\n"
				+ "        exec post_solve { t = l[0][..1]; }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:30: string slice (PSS 3.1 Section 8.6.3) is not yet supported: 'l[0][..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        int arr[3] = {1, 2, 3};\n        bool b;\n"
				+ "        exec post_solve { b = 1 in (arr[0..1]); }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:5:36: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'arr[0..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        int v = 5;\n        int w;\n"
				+ "        exec post_solve { w = v[1..]; }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:5:30: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'v[1..]'\n" },
			{ "component pss_top {\n    action root_a {\n        string s = \"ab\";\n        exec post_solve {\n"
				+ "            s.size();\n        }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:12: string method 'size' (PSS 3.1 Section 7.6.3) is not yet supported: 's.size()'\n" },
			{ "component pss_top {\n    action root_a {\n        list<string> l = {\"a\", \"b\"};\n        string s;\n"
				+ "        exec post_solve { s = l.join(\",\"); }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:30: list method 'join' (PSS 3.1 Section 7.9.3.2) is not yet supported: 'l.join(\",\")'\n" },
			{ "component pss_top {\n    action root_a {\n        array<bit[8], 2> a = {65, 66};\n        string s;\n"
				+ "        exec post_solve { s = a.str_from_chars(); }\n    }\n}\n",
				"[T] PSS-ERROR: [UNSUPPORTED] f0.pss:5:30: array method 'str_from_chars' (PSS 3.1 Section 7.9.2.2) is not yet supported: "
				+ "'a.str_from_chars()'\n" },
		};
		for (String[] c : cases) {
			assertEquals(c[1], run(c[0]), c[0]);
		}
	}

	/**
	 * A slice that ends the operand of unique without braces selects the elements that
	 * are unique (PSS 3.1 Section 13.1.10): it is no string slice and no misplaced slice,
	 * and an operand that is not an array or a list is reported with its slice.
	 */
	@Test
	void sliceOnTheOperandOfUniqueSelectsElements() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    action root_a {\n        rand int v;\n"
				+ "        constraint unique v[1..2];\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 13.1.10] f0.pss:4:26: the operand of unique without braces shall be"
				+ " an array or a list: 'v[1..2]'\n" },
			{ "component pss_top {\n    action root_a {\n        string s = \"abc\";\n"
				+ "        constraint unique s[..1];\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 13.1.10] f0.pss:4:26: the operand of unique without braces shall be"
				+ " an array or a list: 's[..1]'\n" },
			{ "struct s_s {\n    rand bit[4] v[2];\n}\ncomponent pss_top {\n    action root_a {\n        rand s_s ps[2];\n"
				+ "        constraint unique ps[0..1].v;\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:7:26: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'ps[0..1]'\n" },
		};
		for (String[] c : cases) {
			assertEquals(c[1], run(c[0]), c[0]);
		}
		assertEquals("t=01\n", generate("component pss_top {\n    action root_a {\n        rand bit[1] t[3];\n"
			+ "        constraint unique t[1..];\n        constraint t[1] == 0;\n"
			+ "        exec body ASM = \"\"\"t={{t[1]}}{{t[2]}}\"\"\";\n    }\n}\n"));
	}

	/**
	 * A slice that does not end a reference path (B.18, B.19), or that is the target of
	 * an assignment (7.6.2), is no legal PSS 3.1 whatever the type, so it is an error
	 * also in a statement that is never evaluated.
	 */
	@Test
	void sliceThatDoesNotEndAReferencePathIsAnError() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    int ps[2];\n    bind ps[0..1] *;\n    action root_a { }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:3:9: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'ps[0..1]'\n" },
			{ "component pss_top {\n    action a1 { }\n    action root_a {\n        a1 b;\n        a1 c;\n"
				+ "        activity { b; c; }\n        constraint parallel { b[0..1], c }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:7:30: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 'b[0..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        string s = \"abc\";\n        int n;\n"
				+ "        exec post_solve { if (n == 1) { n = s[0..1].size(); } }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 8.6.3] f0.pss:5:44: a slice '[a..b]' applies only to a string, or to an array"
				+ " or list as the collection of 'in' or the operand of 'unique': 's[0..1]'\n" },
			{ "component pss_top {\n    action root_a {\n        string s = \"abcd\";\n        int n;\n"
				+ "        exec post_solve { if (n == 1) { s[1..2] = \"xy\"; } }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 7.6.2] f0.pss:5:40: a slice '[a..b]' shall not be the target of an"
				+ " assignment: 's[1..2]'\n" },
			{ "component pss_top {\n    action root_a {\n        int arr[3];\n"
				+ "        exec post_solve { arr[..1] += 1; }\n    }\n}\n",
				"[T] PSS-ERROR: [PSS 3.1 Section 7.6.2] f0.pss:4:26: a slice '[a..b]' shall not be the target of an"
				+ " assignment: 'arr[..1]'\n" },
		};
		for (String[] c : cases) {
			assertEquals(c[1], run(c[0]), c[0]);
		}
	}

	/** A slice in a template reference is parsed from no file, so its message has no location. */
	@Test
	void sliceInATemplateReferenceHasNoLocation() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] string slice (PSS 3.1 Section 8.6.3) is not yet supported: 's[0..1]'\n",
			run(false, "component pss_top {\n    action root_a {\n        string s = \"abc\";\n"
				+ "        exec body C = \"\"\"{{s[0..1]}}\"\"\";\n    }\n}\n"));
	}

	/** A cast to a floating-point type is no finding of the scan; it is reported when the visitor reaches it. */
	@Test
	void floatCastIsReportedWhenVisited() throws Exception {
		assertEquals(lrm("f0.pss:5:16", "cast to a floating-point type (PSS 3.1 Section 7.12.1)",
			"(float32)2"),
			run("component pss_top {\n    action root_a {\n        int x;\n        exec post_solve {\n"
				+ "            x = (float32) 2;\n        }\n    }\n}\n"));
	}

	/**
	 * A template reference is parsed from no file, so its message has no location. It is
	 * parsed while the test file is written.
	 */
	@Test
	void floatConstantInATemplateReferenceHasNoLocation() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] floating-point constant (PSS 3.1 Section 4.6.2) is not yet supported: '1.0'\n",
			run(false, "component pss_top {\n    action root_a {\n        list<int> l = {1, 2};\n"
				+ "        exec body C = \"\"\"li x1, {{l[1.0]}}\"\"\";\n    }\n}\n"));
	}

	/**
	 * A quoted-string target template is inserted verbatim (PSS 3.1 Section 20.5); one that
	 * holds '{{', also through escape sequences, is reported by the visitor at the
	 * characters that give the '{{' that opens the mustache as in a triple-quoted string,
	 * quoting them as written.
	 */
	@Test
	void mustacheInAQuotedTemplateIsReported() throws Exception {
		String[][] cases = {
			{ "exec body ASM = \"x={{x}}\";", "f0.pss:4:27", "{{x}}" },
			{ "exec body C = \"\\t{{{x}}} {{y}}\";", "f0.pss:4:26", "{{x}}" },
			{ "exec body C = \"# {{ x={{x}}\";", "f0.pss:4:30", "{{x}}" },
			{ "exec header C = \"\\173\\173 x\";", "f0.pss:4:25", "\\173\\173 x" },
		};
		for (String[] c : cases) {
			assertEquals(lrm(c[1], "mustache in a quoted-string target template (PSS 3.1 Section 20.5)", c[2]),
				run("component pss_top {\n    action root_a {\n        rand bit[4] x;\n        " + c[0] + "\n    }\n}\n"),
				c[0]);
		}
		assertEquals("x={x} \"\"\"\nA\n",
			generate("component pss_top {\n    action root_a {\n        exec body ASM = \"x=\\173x} \\\"\\\"\\\"\";\n"
				+ "        exec body C = \"A\";\n    }\n}\n"));
	}

	/**
	 * A mustache in a target template opens at the last '{{' before its '}}', and its
	 * reference may have white space around it; a '{{' without '}}' is text, and so is
	 * one that another '{{' follows before the next '}}'. A directly named enum item prints
	 * its name, in every target language. A triple-quoted string expression
	 * keeps its double quotes.
	 */
	@Test
	void mustacheReferencesInTripleQuotedTemplates() throws Exception {
		assertEquals("5 5 5 {{ x\nA B Y 5 say \"hi\" now\nA B\n# {{ open\nli 5\n",
			generate("package p {\n    enum q_e { X = 11, Y = 12 };\n}\ncomponent pss_top {\n    enum e_t { A = 5, B = 7 };\n"
				+ "    action root_a {\n        int x = 5;\n        string s = \"\"\"say \"hi\" now\"\"\";\n"
				+ "        exec body ASM = \"\"\"{{ x }} {{x\t}} {{\n x\n}} {{ x\"\"\";\n"
				+ "        exec body C = \"\"\"{{A}} {{e_t::B}} {{p::q_e::Y}} {{x}} {{s}}\"\"\";\n"
				+ "        exec body ASM = \"\"\"{{A}} {{e_t::B}}\"\"\";\n"
				+ "        exec body ASM = \"\"\"# {{ open\nli {{x}}\"\"\";\n    }\n}\n"));
	}

	/**
	 * The template array syntax is an error for an element type that is a component,
	 * action, or flow or resource object type (PSS 3.1 Section 7.9.2). The message names
	 * the declaration to write where PSS 3.1 allows one: the square array syntax for a
	 * field that may hold such an array (Sections 9.1.4, 9.3.4, 9.4.2, 11.3.1.1), and the
	 * reference type where a reference may stand (Section 7.10.1 a)).
	 */
	@Test
	void templateArrayOfModelingElementsIsAnError() throws Exception {
		String top = "component pss_top {\n    action root_a { }\n}\n";
		String[][] cases = {
			{ "component sub_c { }\ncomponent pss_top {\n    array<sub_c, 2> subs;\n    action root_a { }\n}\n",
				"f0.pss:3:4", "component type 'sub_c'; declare 'sub_c subs[2]'" },
			{ "component pss_top {\n    action sub_a { }\n    action root_a {\n        array<sub_a, 2> subs;\n    }\n}\n",
				"f0.pss:4:8", "action type 'sub_a'; declare 'sub_a subs[2]'" },
			{ "buffer b_t { }\ncomponent pss_top {\n    action root_a {\n        array<b_t, 3> bufs;\n    }\n}\n",
				"f0.pss:4:8", "buffer type 'b_t'; declare 'input b_t bufs[3]' or 'output b_t bufs[3]'" },
			{ "resource r_t { }\ncomponent pss_top {\n    action root_a {\n        array<r_t, 2> rs;\n    }\n}\n",
				"f0.pss:4:8", "resource type 'r_t'; declare 'lock r_t rs[2]' or 'share r_t rs[2]'" },
			{ "component sub_c { }\ncomponent pss_top {\n    action root_a {\n        array<sub_c, 2> cs;\n    }\n}\n",
				"f0.pss:4:8", "component type 'sub_c'; write the reference type 'array<ref sub_c,2>'" },
			{ "component sub_c { }\ncomponent pss_top {\n    list<array<sub_c, 2>> l;\n    action root_a { }\n}\n",
				"f0.pss:3:9", "component type 'sub_c'; write the reference type 'array<ref sub_c,2>'" },
			{ "buffer b_t { }\nstruct s_t {\n    array<b_t, 3> bufs;\n}\n" + top,
				"f0.pss:3:4", "buffer type 'b_t'" },
			{ "struct s_t {\n    array<r_t, 2> rs;\n}\nresource r_t { }\n" + top,
				"f0.pss:2:4", "resource type 'r_t'" },
			{ "component pss_top {\n    action sub_a { }\n    array<sub_a, 2> subs;\n    action root_a { }\n}\n",
				"f0.pss:3:4", "action type 'sub_a'" },
			{ "component sub_c { }\nstruct s_t {\n    array<sub_c, 2> cs;\n}\n" + top,
				"f0.pss:3:4", "component type 'sub_c'" },
			{ "buffer b_t { }\ncomponent pss_top {\n    action root_a {\n        exec post_solve { array<b_t, 2> x; }\n"
				+ "    }\n}\n", "f0.pss:4:26", "buffer type 'b_t'; write the reference type 'array<ref b_t,2>'" },
			{ "stream s_t { }\nfunction void f(array<s_t, 2> p);\n" + top,
				"f0.pss:2:16", "stream type 's_t'; write the reference type 'array<ref s_t,2>'" },
			{ "state s_t { }\nstruct c_t {\n    list<array<s_t, 2>> l;\n}\n" + top,
				"f0.pss:3:9", "state type 's_t'" },
			{ "component sub_c { }\ncomponent pss_top {\n    array<sub_c, 2> x, y;\n    action root_a { }\n}\n",
				"f0.pss:3:4", "component type 'sub_c'; declare 'sub_c x[2], y[2]'" },
			{ "buffer b_t { }\ncomponent pss_top {\n    action root_a {\n        array<b_t, 3> a, b, c;\n    }\n}\n",
				"f0.pss:4:8", "buffer type 'b_t'; declare 'input b_t a[3], b[3], c[3]' or 'output b_t a[3], b[3], c[3]'" },
			{ "component pss_top {\n    action sub_a { }\n    action root_a {\n        array<sub_a, 2> subs[3];\n    }\n}\n",
				"f0.pss:4:8", "action type 'sub_a'" },
		};
		for (String[] c : cases) {
			assertEquals("[T] PSS-ERROR: [PSS 3.1 Section 7.9.2] " + c[1] + ": the template array syntax cannot be used for "
				+ c[2] + "\n", run(c[0]), c[0]);
		}
		// A flow or resource object array may be a field of an object of the same kind
		// only (PSS 3.1 Section 9.3.1 c)).
		assertEquals("[T] PSS-ERROR: [PSS 3.1 Section 9.3.1] f0.pss:3:4: An instance field of buffer type 'b_t' is declared"
			+ " only in a buffer type, as its data attribute: 'array<b_t, 2> rparts;'\n",
			run("buffer b_t { }\nresource r_t {\n    array<b_t, 2> rparts;\n}\n" + top));
		assertEquals("", generate("buffer b_t { }\nbuffer c_t {\n    array<b_t, 2> parts;\n}\n"
			+ "resource r_t { }\nresource q_t {\n    array<r_t, 2> rparts;\n}\n" + top));
	}

	/**
	 * PSSGen disregards annotations and does not read the width of an annotation
	 * attribute, which may be any constant expression (PSS 3.1 Sections 7.2.1, 7.13).
	 */
	@Test
	void widthOfAnAnnotationAttributeIsNotRead() throws Exception {
		assertEquals("", generate("annotation my_ann {\n    bit[0x8] level;\n    list<bit[2 + 2]> l;\n}\n"
			+ "component pss_top {\n    action root_a { }\n}\n"));
	}
}
