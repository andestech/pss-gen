package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.cli.PSSGenMain;

/**
 * A bound of the value domain of an integer type is a constant expression (PSS 3.1
 * Section 7.2.1, Syntax 9, and Section 8.2). A bound that reads a field of the type that
 * declares the field with the domain is an error; a bound built of literals, static
 * constants and enumeration items is accepted.
 */
class DomainBoundConstantTest {

	@TempDir
	Path tmp;

	/** Runs PSSGen on text as f0.pss and returns the output without its time stamps and directory. */
	private String run(String text, int expected) throws Exception {
		Path f = tmp.resolve("f0.pss");
		Files.write(f, text.getBytes(StandardCharsets.UTF_8));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(out, true, "UTF-8")) {
			status = PSSGenMain.run(new String[] { f.toString(), "-o", tmp.resolve("test.s").toString(),
				"-root", "pss_top::root_a" }, o, o);
		}
		String log = out.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "[T] ");
		assertEquals(expected, status, log);
		return log.replace(tmp.toString() + "/", "");
	}

	private static String error(String where, String bound, String field, String type, String text) {
		return "[T] PSS-ERROR: [PSS 3.1 Section 7.2.1] " + where + ": The domain bound '" + bound
			+ "' reads the field '" + field + "' of '" + type
			+ "'; a domain bound is a constant expression: '" + text + "'\n";
	}

	/** The root action with the lines of body as its members, after an enumeration and a package. */
	private static String action(String... body) {
		StringBuilder s = new StringBuilder("enum e_t { A, B, C };\npackage p {\n    const int N = 4;\n}\n"
			+ "component pss_top {\n    action root_a {\n");
		for (String line : body)
			s.append("        ").append(line).append('\n');
		return s.append("    }\n}\n").toString();
	}

	/** A bound that is a field, also one that is random, in a single value and in each place of a range. */
	@Test
	void aFieldAsABound() throws Exception {
		assertEquals(error("f0.pss:8:24", "lo", "lo", "root_a", "rand bit[8] in [lo] b;"),
			run(action("bit[8] lo = 4;", "rand bit[8] in [lo] b;"), 1));
		assertEquals(error("f0.pss:8:27", "0..hi", "hi", "root_a", "rand bit[8] in [0..hi] b;"),
			run(action("rand bit[4] hi;", "rand bit[8] in [0..hi] b;"), 1));
		assertEquals(error("f0.pss:8:19", "lo..", "lo", "root_a", "bit[8] in [lo..] b = 9;"),
			run(action("bit[8] lo = 4;", "bit[8] in [lo..] b = 9;"), 1));
		assertEquals(error("f0.pss:8:21", "..lo", "lo", "root_a", "bit[8] in [..lo] b;"),
			run(action("bit[8] lo = 4;", "bit[8] in [..lo] b;"), 1));
		assertEquals(error("f0.pss:8:30", "3..lo", "lo", "root_a", "rand bit[8] in [1, 3..lo] b;"),
			run(action("bit[8] lo = 4;", "rand bit[8] in [1, 3..lo] b;"), 1));
	}

	/** The field may be declared after the field with the domain; the message names the first field read. */
	@Test
	void aFieldDeclaredAfterItsUse() throws Exception {
		assertEquals(error("f0.pss:7:24", "lo", "lo", "root_a", "rand bit[8] in [lo] b;"),
			run(action("rand bit[8] in [lo] b;", "bit[8] lo = 4;"), 1));
		assertEquals(error("f0.pss:7:24", "lo..hi", "lo", "root_a", "rand bit[8] in [lo..hi] b;"),
			run(action("rand bit[8] in [lo..hi] b;", "bit[8] lo = 4;", "bit[8] hi = 9;"), 1));
	}

	/** A field read inside an expression, through this, as the head of a path, as an index or as an argument. */
	@Test
	void aFieldInsideABound() throws Exception {
		assertEquals(error("f0.pss:8:31", "p::N + lo * 2", "lo", "root_a", "rand bit[8] in [p::N + lo * 2] b;"),
			run(action("bit[8] lo = 4;", "rand bit[8] in [p::N + lo * 2] b;"), 1));
		assertEquals(error("f0.pss:8:29", "this.lo", "lo", "root_a", "rand bit[8] in [this.lo] b;"),
			run(action("bit[8] lo = 4;", "rand bit[8] in [this.lo] b;"), 1));
		assertEquals(error("f0.pss:8:24", "l[0]", "l", "root_a", "rand bit[8] in [l[0]] b;"),
			run(action("list<bit[8]> l = {4};", "rand bit[8] in [l[0]] b;"), 1));
		assertEquals(error("f0.pss:9:26", "K[lo]", "lo", "root_a", "rand bit[8] in [K[lo]] b;"),
			run(action("static const array<bit[8], 2> K = {4, 5};", "bit[8] lo = 1;",
				"rand bit[8] in [K[lo]] b;"), 1));
		assertEquals(error("f0.pss:10:26", "f(lo)", "lo", "root_a", "rand bit[8] in [f(lo)] b;"),
			run("pure function int f(int x) {\n    return x;\n}\n"
				+ action("bit[8] lo = 4;", "rand bit[8] in [f(lo)] b;").replace("enum e_t { A, B, C };\n", ""), 1));
	}

	/** A field of a struct, and the element type of a collection. */
	@Test
	void theOtherPlacesOfADomain() throws Exception {
		assertEquals(error("f0.pss:3:20", "n", "n", "s_t", "rand bit[8] in [n] m;"),
			run("struct s_t {\n    bit[8] n = 2;\n    rand bit[8] in [n] m;\n}\n"
				+ "component pss_top {\n    action root_a {\n        rand s_t s;\n    }\n}\n", 1));
		assertEquals(error("f0.pss:8:24", "lo", "lo", "root_a", "list<bit[8] in [lo]> l;"),
			run(action("bit[8] lo = 4;", "list<bit[8] in [lo]> l;"), 1));
	}

	/** Literals, static constants of the type or a package, enumeration items and a pure function of them are constants. */
	@Test
	void constantBoundsAreAccepted() throws Exception {
		run(action("bit[8] lo = 4;", "rand bit[8] in [4] b;"), 0);
		run(action("rand bit[8] in [K..K + p::N] b;", "static const int K = 3;"), 0);
		run(action("rand e_t e;", "rand bit[8] in [B] b;"), 0);
		run("pure function int f(int x) {\n    return x;\n}\n"
			+ action("static const int K = 3;", "rand bit[8] in [f(K)] b;"), 0);
	}
}
