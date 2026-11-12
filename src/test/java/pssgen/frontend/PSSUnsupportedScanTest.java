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
 * a PSS 3.0 construct that PSSGen parses but does not implement is reported by the scan
 * even when it is the only one.
 */
class PSSUnsupportedScanTest {

	@TempDir
	Path tmp;

	private String run(String... files) throws Exception {
		return run(true, files);
	}

	/** noOutput: the run stops before it writes the test file */
	private String run(boolean noOutput, String... files) throws Exception {
		List<String> args = new ArrayList<>();
		for (int i = 0; i < files.length; i++) {
			Path f = tmp.resolve("f" + i + ".pss");
			Files.write(f, files[i].getBytes(StandardCharsets.UTF_8));
			args.add(f.toString());
		}
		args.add("-o");
		args.add(tmp.resolve("test.s").toString());
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(out, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String text = out.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "[T] ");
		assertEquals(1, status, text);
		if (noOutput)
			assertFalse(Files.exists(tmp.resolve("test.s")), text);
		return text.replace(tmp.toString() + "/", "");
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
	void singleUnsupportedKeepsTheVisitorMessage() throws Exception {
		String text = run("component pss_top {\n    typedef bit[8] byte_t;\n    action root_a { }\n}\n");
		assertTrue(text.matches("PSSGenVisitor\\.visitTypedef_declaration\\(\\), Ln\\d+: Syntax is not yet supported: 'typedefbit\\[8\\]byte_t;'\n"), text);
	}

	/** #50: default disable is supported, so it is no finding next to one that is. */
	@Test
	void defaultDisableIsNotReported() throws Exception {
		String text = run("component pss_top {\n    typedef bit[8] byte_t;\n    action root_a {\n        rand bit[8] v;\n"
			+ "        constraint default disable v;\n    }\n}\n");
		assertTrue(text.matches("PSSGenVisitor\\.visitTypedef_declaration\\(\\), Ln\\d+: Syntax is not yet supported: 'typedefbit\\[8\\]byte_t;'\n"), text);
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
	void eachInheritanceConstructAloneKeepsTheVisitorMessage() throws Exception {
		String[][] cases = {
			{ "component base_c { }\ncomponent pss_top : base_c {\n    action root_a { }\n}\n", "visitComponent_super_spec", ":base_c" },
			{ "component pss_top {\n    action base_a { }\n    action root_a : base_a { }\n}\n", "visitAction_super_spec", ":base_a" },
			{ "component pss_top {\n    struct base_s { }\n    struct der_s : base_s { }\n    action root_a { }\n}\n",
				"visitStruct_super_spec", ":base_s" },
			{ "component pss_top {\n    abstract action base_a { }\n    action root_a { }\n}\n",
				"visitAbstract_action_declaration", "abstractactionbase_a{}" },
		};
		for (String[] c : cases) {
			String text = run(c[0]);
			assertEquals("PSSGenVisitor." + c[1] + "(), Ln" + text.replaceAll("(?s)^.*\\(\\), Ln(\\d+):.*$", "$1")
				+ ": Syntax is not yet supported: '" + c[2] + "'\n", text);
		}
	}

	/** The PSS-ERROR of one PSS 3.0 finding; label carries its section, text is the construct as getText() gives it. */
	private static String lrm30(String where, String label, String text) {
		return "[T] PSS-ERROR: [UNSUPPORTED] " + where + ": " + label + " is not yet supported: '" + text + "'\n";
	}

	/** One input per construct label of the scan: the label, the location of its first token and the text. */
	@Test
	void eachLrm30ConstructAloneIsReportedByTheScan() throws Exception {
		String[][] cases = {
			{ "component pss_top {\n    action root_a {\n        int x = 1.5;\n    }\n}\n",
				"f0.pss:3:16", "floating-point constant (PSS 3.0 Section 4.6.2)", "1.5" },
			{ "component sub_c { }\ncomponent pss_top {\n    sub_c s;\n    action root_a {\n        exec post_solve {\n"
				+ "            ref sub_c r = (ref sub_c) comp.s;\n        }\n    }\n}\n",
				"f0.pss:6:26", "cast to a reference type (PSS 3.0 Section 7.12.1)", "(refsub_c)comp.s" },
			{ "component pss_top {\n    struct s_t <monitor M> { }\n    action root_a { }\n}\n",
				"f0.pss:2:16", "type category monitor (PSS 3.0 Section 11.3.2)", "monitor" },
			{ "component pss_top {\n    action a { }\n    action root_a {\n        activity {\n            L: atomic { do a; }\n"
				+ "        }\n    }\n}\n",
				"f0.pss:5:15", "atomic block (PSS 3.0 Section 12.3.7)", "atomic{doa;}" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        constraint { dist x in [0..3 := 1]; }\n"
				+ "    }\n}\n",
				"f0.pss:4:21", "dist directive (PSS 3.0 Section 16.1.11)", "distxin[0..3:=1];" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        constraint dist x in [0, 1];\n    }\n}\n",
				"f0.pss:4:19", "dist directive (PSS 3.0 Section 16.1.11)", "distxin[0,1];" },
			{ "component pss_top {\n    action a { }\n    monitor m { activity { do a; } }\n    action root_a { }\n}\n",
				"f0.pss:3:4", "monitor declaration (PSS 3.0 Section 19.1.1)", "monitorm{activity{doa;}}" },
			{ "package p {\n    abstract monitor m { }\n}\ncomponent pss_top {\n    action root_a { }\n}\n",
				"f0.pss:2:4", "abstract monitor declaration (PSS 3.0 Section 19.1.1)", "abstractmonitorm{}" },
			{ "component pss_top {\n    action a { }\n    cover { activity { do a; } }\n    action root_a { }\n}\n",
				"f0.pss:3:4", "cover statement (PSS 3.0 Section 19.1.1)", "cover{activity{doa;}}" },
			{ "component pss_top {\n    action root_a {\n        int x;\n        exec pre_body { x = 1; }\n    }\n}\n",
				"f0.pss:4:8", "exec pre_body (PSS 3.0 Section 22.1.2)", "execpre_body{x=1;}" },
			{ "component pss_top {\n    action root_a {\n        exec pre_body C = \"nop\";\n    }\n}\n",
				"f0.pss:3:8", "exec pre_body (PSS 3.0 Section 22.1.2)", "execpre_bodyC=\"nop\";" },
			{ "component pss_top {\n    action root_a {\n        rand bit[4] x;\n        exec post_solve { randomize x; }\n    }\n}\n",
				"f0.pss:4:26", "randomize statement (PSS 3.0 Section 22.7.12)", "randomizex;" },
			{ "component pss_top {\n    action root_a {\n        exec body { yield; }\n    }\n}\n",
				"f0.pss:3:20", "yield statement (PSS 3.0 Section 22.7.14)", "yield;" },
		};
		for (String[] c : cases) {
			assertEquals(lrm30(c[1], c[2], c[3]), run(c[0]), c[0]);
		}
	}

	/**
	 * A single PSS 3.0 finding stops the run before the visitor runs: here the visitor
	 * would first reach the chandle field, which it rejects on its own, and stop there.
	 */
	@Test
	void singleLrm30FindingStopsBeforeTheVisitor() throws Exception {
		assertEquals(lrm30("f0.pss:4:20", "yield statement (PSS 3.0 Section 22.7.14)", "yield;"),
			run("component pss_top {\n    action root_a {\n        chandle h;\n        exec body { yield; }\n    }\n}\n"));
	}

	@Test
	void lrm30AndOtherConstructsReportedTogetherInFileOrder() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:2:4: yield statement (PSS 3.0 Section 22.7.14) is not yet supported: 'yield;'\n"
			+ "f0.pss:4:0: abstract monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: 'abstractmonitorm{}'\n"
			+ "f1.pss:1:0: PSSGenVisitor.visitExtend_stmt(): Syntax is not yet supported: 'extendmonitorm{}'\n",
			run("function void f() {\n    yield;\n}\nabstract monitor m { }\ncomponent pss_top {\n    action root_a { }\n}\n",
				"extend monitor m { }\n"));
	}

	/** The monitor activity statements of PSS 3.0 Section 19.3 parse; the scan reports the monitor only. */
	@Test
	void monitorActivityStatementsAreReportedWithTheMonitor() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:4:4: monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: 'monitorsub_m{activity{doa;}}'\n"
			+ "f0.pss:5:4: monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: 'monitorm{bh,h2;sub_ms;"
			+ "staticconstintK=1;activity{concat{doa;eventuallyh;}overlap{doa;dob;}L:schedule{}"
			+ "select{eventually{}sequence{h2;}}eventuallydoa;;M:dosub_m;s;constrainth.n==1;}constraintc{h.n>0;}}'\n"
			+ "f0.pss:22:4: cover statement (PSS 3.0 Section 19.1.1) is not yet supported: 'c1:coverm;'\n",
			run("component pss_top {\n    action a { }\n    action b { rand int n; }\n"
				+ "    monitor sub_m { activity { do a; } }\n"
				+ "    monitor m {\n        b h, h2;\n        sub_m s;\n        static const int K = 1;\n"
				+ "        activity {\n            concat { do a; eventually h; }\n            overlap { do a; do b; }\n"
				+ "            L: schedule { }\n            select { eventually { } sequence { h2; } }\n"
				+ "            eventually do a;;\n            M: do sub_m;\n            s;\n"
				+ "            constraint h.n == 1;\n        }\n        constraint c { h.n > 0; }\n    }\n"
				+ "    action root_a { int overlap = 1; }\n    c1: cover m;\n}\n"));
	}

	@Test
	void constructInsideAMonitorIsNotReportedSeparately() throws Exception {
		assertEquals(lrm30("f0.pss:3:4", "monitor declaration (PSS 3.0 Section 19.1.1)",
			"monitorm{staticconstintK=1.5;activity{doa;}}"),
			run("component pss_top {\n    action a { }\n    monitor m { static const int K = 1.5; activity { do a; } }\n"
				+ "    action root_a { }\n}\n"));
	}

	/**
	 * A traversal in a monitor activity takes the in-line constraint of PSS 3.0 Sections
	 * 19.3.1 and 19.3.9, 'with' constraint_set without a trailing ';', and also the form
	 * with the ';' that an action activity requires.
	 */
	@Test
	void monitorTraversalInlineConstraintsParse() throws Exception {
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] 3 unsupported constructs:\n"
			+ "f0.pss:3:4: monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: "
			+ "'monitorm1{rdr;activity{rwithlock_mode==1;}}'\n"
			+ "f0.pss:4:4: monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: "
			+ "'monitorm2{activity{dordwith{lock_mode==1;}}}'\n"
			+ "f0.pss:5:4: monitor declaration (PSS 3.0 Section 19.1.1) is not yet supported: "
			+ "'monitorm3{m1s;activity{swith{r.lock_mode==1;};L:dom2with{}s;}}'\n",
			run("component pss_top {\n    action rd { rand int lock_mode; }\n"
				+ "    monitor m1 { rd r; activity { r with lock_mode == 1; } }\n"
				+ "    monitor m2 { activity { do rd with { lock_mode == 1; } } }\n"
				+ "    monitor m3 { m1 s; activity { s with { r.lock_mode == 1; }; L: do m2 with { } s; } }\n"
				+ "    action root_a { }\n}\n"));
	}

	/** A cast to a floating-point type is no finding of the scan; it is reported when the visitor reaches it. */
	@Test
	void floatCastIsReportedWhenVisited() throws Exception {
		assertEquals(lrm30("f0.pss:5:16", "cast to a floating-point type (PSS 3.0 Section 7.12.1)",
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
		assertEquals("[T] PSS-ERROR: [UNSUPPORTED] floating-point constant (PSS 3.0 Section 4.6.2) is not yet supported: '1.0'\n",
			run(false, "component pss_top {\n    action root_a {\n        list<int> l = {1, 2};\n"
				+ "        exec body C = \"li x1, {{l[1.0]}}\";\n    }\n}\n"));
	}
}
