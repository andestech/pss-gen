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
 * The two-bound width bit[msb:lsb], which PSS 3.1 removed (Section 7.2.1, Syntax 9), is an
 * error that names the single-bound width to write instead. A width of zero, bit[0], is
 * an error as well: a width is a positive integer value (Section 7.2.1 c)). A width over
 * 16777216, the largest PSSGen takes, is an error that names that limit.
 */
class IntegerWidthTest {

	@TempDir
	Path tmp;

	/** Runs PSSGen on text as f0.pss, which must fail, and returns the output without its time stamps and directory. */
	private String run(String text) throws Exception {
		Path f = tmp.resolve("f0.pss");
		Files.write(f, text.getBytes(StandardCharsets.UTF_8));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(out, true, "UTF-8")) {
			status = PSSGenMain.run(new String[] { f.toString(), "-o", tmp.resolve("test.s").toString(),
				"-root", "pss_top::root_a" }, o, o);
		}
		String log = out.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "[T] ");
		assertEquals(1, status, log);
		return log.replace(tmp.toString() + "/", "");
	}

	private static String error(String where, String width, String single, String text) {
		return "[T] PSS-ERROR: [PSS 3.1 Section 7.2.1] " + where + ": The two-bound width '" + width
			+ "' was removed in PSS 3.1; write the single-bound width '" + single + "': '" + text + "'\n";
	}

	private static String zero(String where, String width, String text) {
		return "[T] PSS-ERROR: [PSS 3.1 Section 7.2.1] " + where + ": The width of '" + width
			+ "' is zero; a width is a constant positive integer value: '" + text + "'\n";
	}

	private static String large(String where, String atom, String width, String text) {
		return "[T] PSS-ERROR: [PSS 3.1 Section 7.2.1] " + where + ": The width " + width + " of '" + atom + "[" + width
			+ "]' is larger than 16777216, the largest width PSSGen takes: '" + text + "'\n";
	}

	private static final String PKG = "package p {\n    const int N = 4;\n}\n";

	/** A field of the root action with type t, after the package p that declares N. */
	private static String field(String t) {
		return PKG + "component pss_top {\n    action root_a {\n        " + t + " w;\n    }\n}\n";
	}

	/**
	 * Both bounds integer numbers: |msb - lsb| + 1 as a decimal number, also with a lower
	 * bound other than 0, bounds in another base or a lower bound above the upper one.
	 */
	@Test
	void numberBounds() throws Exception {
		assertEquals(error("f0.pss:6:8", "bit[4:0]", "bit[5]", "bit[4:0] w;"), run(field("bit[4:0]")));
		assertEquals(error("f0.pss:6:8", "int[63:0]", "int[64]", "int[63:0] w;"), run(field("int[63:0]")));
		assertEquals(error("f0.pss:6:8", "bit[12:4]", "bit[9]", "bit[12:4] w;"), run(field("bit[12:4]")));
		assertEquals(error("f0.pss:6:8", "bit[7:'h1]", "bit[7]", "bit[7:'h1] w;"), run(field("bit[7:'h1]")));
		assertEquals(error("f0.pss:6:8", "bit['h1F:0]", "bit[32]", "bit['h1F:0] w;"), run(field("bit['h1F:0]")));
		assertEquals(error("f0.pss:6:8", "bit[0x1F:0]", "bit[32]", "bit[0x1F:0] w;"), run(field("bit[0x1F:0]")));
		assertEquals(error("f0.pss:6:8", "bit[0:7]", "bit[8]", "bit[0:7] w;"), run(field("bit[0:7]")));
	}

	/** Lower bound 0 and an upper bound E-1: E. */
	@Test
	void upperBoundMinusOne() throws Exception {
		assertEquals(error("f0.pss:6:8", "bit[p::N-1:0]", "bit[p::N]", "bit[p::N-1:0] w;"), run(field("bit[p::N-1:0]")));
		assertEquals(error("f0.pss:6:8", "bit[2*p::N-1:0]", "bit[2*p::N]", "bit[2*p::N-1:0] w;"),
			run(field("bit[2*p::N-1:0]")));
	}

	/** Lower bound 0 and another upper bound E: E+1. */
	@Test
	void upperBoundPlusOne() throws Exception {
		assertEquals(error("f0.pss:6:8", "bit[p::N:0]", "bit[p::N+1]", "bit[p::N:0] w;"), run(field("bit[p::N:0]")));
		assertEquals(error("f0.pss:6:8", "bit[p::N-2:0]", "bit[p::N-2+1]", "bit[p::N-2:0] w;"), run(field("bit[p::N-2:0]")));
	}

	/** An upper bound whose operator binds less tightly than '+' is parenthesized. */
	@Test
	void upperBoundParenthesized() throws Exception {
		assertEquals(error("f0.pss:6:8", "bit[p::N<<2:0]", "bit[(p::N<<2)+1]", "bit[p::N<<2:0] w;"),
			run(field("bit[p::N<<2:0]")));
		assertEquals(error("f0.pss:6:8", "bit[p::N|1:0]", "bit[(p::N|1)+1]", "bit[p::N|1:0] w;"),
			run(field("bit[p::N|1:0]")));
		assertEquals(error("f0.pss:6:8", "bit[p::N<<1-1:0]", "bit[(p::N<<1-1)+1]", "bit[p::N<<1-1:0] w;"),
			run(field("bit[p::N<<1-1:0]")));
	}

	/** Another lower bound L with an upper bound E that is not a plain decimal number: E-L+1. */
	@Test
	void nonZeroLowerBound() throws Exception {
		assertEquals(error("f0.pss:6:8", "bit[p::N:1]", "bit[p::N-1+1]", "bit[p::N:1] w;"), run(field("bit[p::N:1]")));
		assertEquals(error("f0.pss:6:8", "bit[p::N<<1:2]", "bit[(p::N<<1)-2+1]", "bit[p::N<<1:2] w;"),
			run(field("bit[p::N<<1:2]")));
		assertEquals(error("f0.pss:6:8", "bit[p::N:'h1]", "bit[p::N-'h1+1]", "bit[p::N:'h1] w;"), run(field("bit[p::N:'h1]")));
	}

	/**
	 * Every place of an integer type: the message quotes the construct that holds it,
	 * with the qualifiers of a field, from its first token.
	 */
	@Test
	void placesOfTheType() throws Exception {
		String top = "component pss_top {\n    action root_a { }\n}\n";
		assertEquals(error("f0.pss:3:8", "bit[7:0]", "bit[8]", "rand bit[7:0] v;"),
			run("component pss_top {\n    action root_a {\n        rand bit[7:0] v;\n    }\n}\n"));
		assertEquals(error("f0.pss:2:4", "bit[7:0]", "bit[8]", "static const bit[7:0] K = 1;"),
			run("package q {\n    static const bit[7:0] K = 1;\n}\n" + top));
		assertEquals(error("f0.pss:1:9", "bit[7:0]", "bit[8]", "bit[7:0] f(int x)"),
			run("function bit[7:0] f(int x);\n" + top));
		assertEquals(error("f0.pss:1:16", "bit[7:0]", "bit[8]", "bit[7:0] x"),
			run("function void f(bit[7:0] x);\n" + top));
		assertEquals(error("f0.pss:3:26", "bit[7:0]", "bit[8]", "map<int, bit[7:0]> m;"),
			run("component pss_top {\n    action root_a {\n        exec post_solve { map<int, bit[7:0]> m; }\n    }\n}\n"));
		assertEquals(error("f0.pss:2:4", "bit[3:0]", "bit[4]", "bit[3:0] n;"),
			run("struct s_t {\n    bit[3:0] n;\n}\n" + top));
		assertEquals(error("f0.pss:2:4", "bit[7:0]", "bit[8]", "list<bit[7:0]> levels;"),
			run("annotation my_ann {\n    list<bit[7:0]> levels;\n}\n" + top));
		String ann = "annotation my_ann {\n    int level;\n}\n";
		assertEquals(error("f0.pss:6:25", "bit[7:0]", "bit[8]", "(bit[7:0])3"),
			run(ann + "component pss_top {\n    action root_a {\n        @my_ann{.level = (bit[7:0])3}\n        int x;\n    }\n}\n"));
		assertEquals(error("f0.pss:6:43", "bit[7:0]", "bit[8]", "(bit[7:0])3"),
			run(ann + "component pss_top {\n    action root_a {\n        exec post_solve { @my_ann{.level = (bit[7:0])3} int x; }\n    }\n}\n"));
	}

	/**
	 * The construct is quoted as the source writes it, on one line: one space where the
	 * source has white space or a comment between two tokens, none where it has neither.
	 */
	@Test
	void theQuoteKeepsTheWhiteSpaceOfTheSource() throws Exception {
		String head = "component pss_top {\n    action root_a {\n        ";
		String tail = "\n    }\n}\n";
		assertEquals(error("f0.pss:3:8", "bit[8:1]", "bit[8]", "rand bit[8:1] a, b;"),
			run(head + "rand\tbit[8:1]\n            a,\n            b;" + tail));
		assertEquals(error("f0.pss:3:8", "bit[8:1]", "bit[8]", "rand bit[8:1] a, b;"),
			run(head + "rand /* x */ bit[8:1] a,   // first\n b;" + tail));
		assertEquals(zero("f0.pss:3:8", "bit[0]", "rand bit[0] v;"), run(head + "rand/**/bit[0]    v;" + tail));
		assertEquals(error("f0.pss:3:8", "bit[7:0]", "bit[8]", "bit [ 7 : 0 ] w = 'h1F;"),
			run(head + "bit [ 7 : 0 ] w = 'h1F;" + tail));
		assertEquals(error("f0.pss:3:37", "int[7:0]", "int[8]", "(int[7:0])x"),
			run(head + "int x; exec post_solve { x = (int[7:0])x; }" + tail));
	}

	/** A width of zero in every place of an integer type, for bit and for int. */
	@Test
	void zeroWidth() throws Exception {
		String top = "component pss_top {\n    action root_a { }\n}\n";
		assertEquals(zero("f0.pss:6:8", "bit[0]", "bit[0] w;"), run(field("bit[0]")));
		assertEquals(zero("f0.pss:6:8", "int[0]", "int[0] w;"), run(field("int[0]")));
		assertEquals(zero("f0.pss:6:8", "bit[0]", "bit[0] in [0] w;"), run(field("bit[0] in [0]")));
		assertEquals(zero("f0.pss:3:8", "bit[0]", "rand bit[0] v;"),
			run("component pss_top {\n    action root_a {\n        rand bit[0] v;\n    }\n}\n"));
		assertEquals(zero("f0.pss:2:4", "int[0]", "static const int[0] K = 0;"),
			run("package q {\n    static const int[0] K = 0;\n}\n" + top));
		assertEquals(zero("f0.pss:1:9", "bit[0]", "bit[0] f(int x)"),
			run("function bit[0] f(int x);\n" + top));
		assertEquals(zero("f0.pss:1:16", "int[0]", "int[0] x"),
			run("function void f(int[0] x);\n" + top));
		assertEquals(zero("f0.pss:3:26", "bit[0]", "map<int, bit[0]> m;"),
			run("component pss_top {\n    action root_a {\n        exec post_solve { map<int, bit[0]> m; }\n    }\n}\n"));
		assertEquals(zero("f0.pss:3:26", "bit[0]", "bit[0] n;"),
			run("component pss_top {\n    action root_a {\n        exec post_solve { bit[0] n; }\n    }\n}\n"));
		assertEquals(zero("f0.pss:2:4", "bit[0]", "bit[0] n;"),
			run("struct s_t {\n    bit[0] n;\n}\n" + top));
		assertEquals(zero("f0.pss:2:4", "bit[0]", "list<bit[0]> levels;"),
			run("annotation my_ann {\n    list<bit[0]> levels;\n}\n" + top));
		String ann = "annotation my_ann {\n    int level;\n}\n";
		assertEquals(zero("f0.pss:6:25", "bit[0]", "(bit[0])3"),
			run(ann + "component pss_top {\n    action root_a {\n        @my_ann{.level = (bit[0])3}\n        int x;\n    }\n}\n"));
		assertEquals(zero("f0.pss:6:43", "int[0]", "(int[0])3"),
			run(ann + "component pss_top {\n    action root_a {\n        exec post_solve { @my_ann{.level = (int[0])3} int x; }\n    }\n}\n"));
	}

	/** A width that is a constant expression with the value zero, in any spelling. */
	@Test
	void zeroWidthInAnotherSpelling() throws Exception {
		assertEquals(zero("f0.pss:6:8", "bit[0x0]", "bit[0x0] w;"), run(field("bit[0x0]")));
		assertEquals(zero("f0.pss:6:8", "bit[00]", "bit[00] w;"), run(field("bit[00]")));
		assertEquals(zero("f0.pss:6:8", "bit['h0]", "bit['h0] w;"), run(field("bit['h0]")));
		assertEquals(zero("f0.pss:6:8", "int[1 - 1]", "int[1 - 1] w;"), run(field("int[1 - 1]")));
		assertEquals(zero("f0.pss:6:8", "int[p::N - 4]", "int[p::N - 4] w;"), run(field("int[p::N - 4]")));
	}

	/** A width that is a constant expression over 16777216, with and without a named constant. */
	@Test
	void largeWidthOfAnExpression() throws Exception {
		String msg = "[T] PSS-ERROR: [PSS 3.1 Section 7.2.1] f0.pss:6:8: The width 33554432 of '%s' is larger"
			+ " than 16777216, the largest width PSSGen takes: '%s w;'\n";
		assertEquals(String.format(msg, "bit[1 << 25]", "bit[1 << 25]"), run(field("bit[1 << 25]")));
		assertEquals(String.format(msg, "bit[p::N << 23]", "bit[p::N << 23]"), run(field("bit[p::N << 23]")));
	}

	/**
	 * A width over 16777216 in the places of an integer type that PSSGen reads, from the
	 * smallest such width to one beyond the range of a Java int and of a Java long.
	 */
	@Test
	void largeWidth() throws Exception {
		String top = "component pss_top {\n    action root_a { }\n}\n";
		assertEquals(large("f0.pss:6:8", "bit", "16777217", "bit[16777217] w;"), run(field("bit[16777217]")));
		assertEquals(large("f0.pss:6:8", "int", "2147483647", "int[2147483647] w;"), run(field("int[2147483647]")));
		assertEquals(large("f0.pss:6:8", "bit", "4294967296", "bit[4294967296] w;"), run(field("bit[4294967296]")));
		assertEquals(large("f0.pss:6:8", "bit", "99999999999999999999", "bit[99999999999999999999] in [0] w;"),
			run(field("bit[99999999999999999999] in [0]")));
		assertEquals(large("f0.pss:3:8", "bit", "16777217", "rand bit[16777217] v;"),
			run("component pss_top {\n    action root_a {\n        rand bit[16777217] v;\n    }\n}\n"));
		assertEquals(large("f0.pss:2:4", "int", "16777217", "static const int[16777217] K = 0;"),
			run("package q {\n    static const int[16777217] K = 0;\n}\n" + top));
		assertEquals(large("f0.pss:1:9", "bit", "16777217", "bit[16777217] f(int x)"),
			run("function bit[16777217] f(int x);\n" + top));
		assertEquals(large("f0.pss:1:16", "int", "16777217", "int[16777217] x"),
			run("function void f(int[16777217] x);\n" + top));
		assertEquals(large("f0.pss:3:26", "bit", "16777217", "map<int, bit[16777217]> m;"),
			run("component pss_top {\n    action root_a {\n        exec post_solve { map<int, bit[16777217]> m; }\n    }\n}\n"));
		assertEquals(large("f0.pss:3:26", "bit", "16777217", "bit[16777217] n;"),
			run("component pss_top {\n    action root_a {\n        exec post_solve { bit[16777217] n; }\n    }\n}\n"));
		assertEquals(large("f0.pss:2:4", "bit", "16777217", "bit[16777217] n;"),
			run("struct s_t {\n    bit[16777217] n;\n}\n" + top));
		assertEquals(large("f0.pss:4:30", "int", "16777217", "(int[16777217])3"),
			run("component pss_top {\n    action root_a {\n        int x;\n        exec post_solve { x = (int[16777217])3; }\n    }\n}\n"));
	}
}
