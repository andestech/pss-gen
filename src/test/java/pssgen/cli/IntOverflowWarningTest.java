package pssgen.cli;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * -warn_int_overflow reports the values that an integer store or an operator at the
 * width of int does not keep, once per site, and changes nothing else of the run.
 */
class IntOverflowWarningTest {

	@TempDir
	Path tmp;

	private static final String TAG = "PSS-WARNING: [INT-OVERFLOW] ";

	/** the output of a run, without the elapsed-time prefix, and the generated test */
	private static final class Run {
		final int status;
		final String log;
		final byte[] test;

		Run(int status, String log, byte[] test) {
			this.status = status;
			this.log = log;
			this.test = test;
		}

		List<String> warnings() {
			return Arrays.stream(log.split("\n")).filter(l -> l.startsWith(TAG))
					.map(l -> l.substring(TAG.length())).collect(Collectors.toList());
		}
	}

	private Run run(String pss, boolean warn) throws Exception {
		Path in = tmp.resolve("test.pss");
		Files.write(in, pss.getBytes(StandardCharsets.UTF_8));
		Path out = tmp.resolve("test.s");
		Files.deleteIfExists(out);
		List<String> args = new ArrayList<String>(Arrays.asList("-seed", "7", in.toString(), "-o", out.toString(),
				"-root", "pss_top::root_a"));
		if (warn)
			args.add("-warn_int_overflow");
		ByteArrayOutputStream bo = new ByteArrayOutputStream();
		int status;
		try (PrintStream o = new PrintStream(bo, true, "UTF-8")) {
			status = PSSGenMain.run(args.toArray(new String[0]), o, o);
		}
		String log = bo.toString("UTF-8").replaceAll("(?m)^\\[\\d+\\.\\d{3}s\\] ", "");
		return new Run(status, log, Files.exists(out) ? Files.readAllBytes(out) : null);
	}

	private String at(int line, int col) {
		return tmp.resolve("test.pss") + ":" + line + ":" + col + ": ";
	}

	private static final String MODEL = String.join("\n",
			"component pss_top {",
			"    action root_a {",
			"        rand int r;",
			"        rand bit[40] u;",
			"        int a;",
			"        int g;",
			"        constraint r < 100;",
			"        exec pre_solve {",
			"            a = 0x100000000;",
			"            g = 65536;",
			"            repeat (3) {",
			"                g = g * g;",
			"            }",
			"        }",
			"        exec body ASM = \"\"\"",
			"    # r={{r}} u={{u}} a={{a}} g={{g}}",
			"\"\"\";",
			"    }",
			"}",
			"");

	@Test
	void warnsOncePerSiteAndKeepsTheTest() throws Exception {
		Run off = run(MODEL, false);
		Run on = run(MODEL, true);
		assertEquals(0, off.status, off.log);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(), off.warnings(), off.log);
		assertEquals(List.of(
				at(9, 12) + "the store into 'pss_top.root_a.a' (int[32]) keeps 0 of the value 4294967296",
				at(12, 16) + "'g*g' at int[32] wraps the value 4294967296 to 0"), on.warnings(), on.log);
		assertArrayEquals(off.test, on.test, "the generated test does not depend on the option");
	}

	@Test
	void wrapAtTheWidthOfTheTargetNamesTheTarget() throws Exception {
		String pss = String.join("\n",
				"component pss_top {",
				"    action root_a {",
				"        bit[3] b = 5;",
				"        int n = 60;",
				"        int t;",
				"        int[16] h;",
				"        int x;",
				"        exec pre_solve {",
				"            t = b << n;",
				"            h = b << n;",
				"            t = (b << n) + x;",
				"            t += b << n;",
				"        }",
				"        exec body ASM = \"\"\"",
				"    # t={{t}} h={{h}}",
				"\"\"\";",
				"    }",
				"}",
				"");
		Run off = run(pss, false);
		Run on = run(pss, true);
		assertEquals(0, off.status, off.log);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(), off.warnings(), off.log);
		assertEquals(List.of(
				at(9, 12) + "'b<<n' at bit[32] (the width of its int[32] target) wraps the value 5764607523034234880 to 0",
				at(11, 12) + "'b<<n' at bit[32] wraps the value 5764607523034234880 to 0",
				at(12, 12) + "'b<<n' at bit[32] wraps the value 5764607523034234880 to 0"),
				on.warnings(), on.log);
		assertArrayEquals(off.test, on.test, "the generated test does not depend on the option");
	}

	@Test
	void valuesKeptAreQuiet() throws Exception {
		String pss = String.join("\n",
				"component pss_top {",
				"    action root_a {",
				"        int a;",
				"        int[64] w;",
				"        bit[32] m;",
				"        rand int r;",
				"        rand int[64] x;",
				"        constraint r == 2147483647;",
				"        constraint x == r * r + r;",
				"        exec pre_solve {",
				"            a = -2147483648;",
				"            a = 2147483647;",
				"            w = 0x100000000;",
				"            w = w * w;",
				"            m = 0xFFFFFFFF;",
				"            a = a - 1;",
				"            int k = 3;",
				"            k += 4;",
				"            a = k << 3;",
				"            a = -k;",
				"            m[7:4] = 3;",
				"            k = 0x40000000;",
				"            bit[64] u = 1;",
				"            u = k + k + u;",
				"            bit[20] d;",
				"            int z = -1623555096;",
				"            a = z & 0x7FFFFFFF;",
				"            d = z & 0x000fffff;",
				"            u = z & 0x7FFFFFFF;",
				"            z = -1;",
				"            a = -((-1*z) & 11'h7FF);",
				"            a = (z << 2) ^ ~z;",
				"            a += z + 0x10;",
				"            a = z | 0x1;",
				"            a = z > 0 ? 1 : -z * 3;",
				"            a = ~0x0;",
				"            bit[36] w = (z << 8) & 0xFFFFFFFFF;",
				"            a = 0;",
				"            a[31:28] = 0xF;",
				"            a[31] = 0;",
				"            a[31] = 1;",
				"            a[30:27] += 1;",
				"        }",
				"        exec body ASM = \"\"\"",
				"    # a={{a}} w={{w}} m={{m}} r={{r}} x={{x}}",
				"\"\"\";",
				"    }",
				"}",
				"");
		Run on = run(pss, true);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(), on.warnings(), on.log);
	}

	@Test
	void zeroExtensionIsReportedWhereItsHighBitsAreRead() throws Exception {
		String pss = String.join("\n",
				"component pss_top {",
				"    action root_a {",
				"        int z;",
				"        bit[64] u;",
				"        int r;",
				"        exec pre_solve {",
				"            z = -4;",
				"            u = z & 0xFFFFFFFFF;",
				"            u += z;",
				"            if (z + 1 < 0x10) r = 1;",
				"            u = (z * 2) / 0x2;",
				"            r = z + 0x100000000;",
				"            u = r < 0 ? z : 0x0;",
				"        }",
				"        exec body ASM = \"\"\"",
				"    # u={{u}} r={{r}}",
				"\"\"\";",
				"    }",
				"}",
				"");
		Run on = run(pss, true);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(
				at(8, 12) + "'z' of 'z&68719476735' is the int[32] value -4, zero-extended to bit[65] as 4294967292",
				at(9, 12) + "'z' of 'u += z' is the int[32] value -4, zero-extended to bit[64] as 4294967292",
				at(10, 12) + "'z' of 'z+1' is the int[32] value -4, zero-extended to bit[65] as 4294967292",
				at(11, 12) + "'z' of 'z*2' is the int[32] value -4, zero-extended to bit[65] as 4294967292",
				at(12, 12) + "the store into 'pss_top.root_a.r' (int[32]) keeps -4 of the value 8589934588",
				at(13, 12) + "'z' of 'r<0?z:0' is the int[32] value -4, zero-extended to bit[65] as 4294967292"),
				on.warnings(), on.log);
	}

	@Test
	void largeUnsignedValuesAreReported() throws Exception {
		String pss = String.join("\n",
				"component pss_top {",
				"    action root_a {",
				"        bit[64] u;",
				"        int r;",
				"        exec pre_solve {",
				"            u = 0xFFFFFFFFFFFFFFFF;",
				"            r = u * 2;",
				"            r = 0x1FFFFFFFFFFFFFFFF;",
				"        }",
				"        exec body ASM = \"\"\"",
				"    # u={{u}} r={{r}}",
				"\"\"\";",
				"    }",
				"}",
				"");
		Run on = run(pss, true);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(
				at(7, 12) + "the store into 'pss_top.root_a.r' (int[32]) keeps -2 of the value 36893488147419103230",
				at(8, 12) + "the store into 'pss_top.root_a.r' (int[32]) keeps -1 of the value 36893488147419103231"),
				on.warnings(), on.log);
	}

	@Test
	void valuesKeptThroughCallsAndNarrowTypesAreQuiet() throws Exception {
		String pss = String.join("\n",
				"component pss_top {",
				"    function int nm(int b) {",
				"        return -((-1*b) & 11'h7FF);",
				"    }",
				"    function int one() {",
				"        return 1;",
				"    }",
				"    function int add(int x, int y) {",
				"        return x + y;",
				"    }",
				"    static const bit[64] K = 1;",
				"    action leaf_a {",
				"    }",
				"    action root_a {",
				"        int a;",
				"        activity {",
				"            do show_a {.a = this.a};",
				"            repeat (one() + add(-(K & 0xFF), 1)) {",
				"                do leaf_a;",
				"            }",
				"        }",
				"        exec pre_solve {",
				"            a = nm(-1);",
				"            int z = -1;",
				"            a = add(-((-1*z) & 11'h7FF), one());",
				"            bit[12] off = 4;",
				"            int[12] imm = -off;",
				"            bit[8] b = 0;",
				"            int[8] c = ~b;",
				"            int[16] h = -1;",
				"            a = h * 0x10000;",
				"        }",
				"    }",
				"    action show_a {",
				"        int a;",
				"        exec body ASM = \"\"\"",
				"    # a={{a}}",
				"\"\"\";",
				"    }",
				"}",
				"");
		Run on = run(pss, true);
		assertEquals(0, on.status, on.log);
		assertEquals(List.of(), on.warnings(), on.log);
	}
}
