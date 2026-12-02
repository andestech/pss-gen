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
}
