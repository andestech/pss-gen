package pssgen.inst;

import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Path;

/**
 * The location that a PSS-ERROR raised by a procedural statement starts with: the input
 * file, the line and the column (counted from 0) of the statement, after the "[...] "
 * tag of the message.
 */
final class StatementLocation {

	private StatementLocation() {
	}

	/**
	 * Returns msg with the location of stmt in pss inserted after its tag.
	 *
	 * @param msg  the message, from "[" or from "PSS-ERROR: [" on
	 * @param in   the file that pss is read from
	 * @param pss  the input
	 * @param stmt the statement, which is alone on exactly one line of pss
	 * @return the located message
	 */
	static String located(String msg, Path in, String pss, String stmt) {
		String[] lines = pss.split("\n", -1);
		int line = -1;
		int col = -1;
		for (int i = 0; i < lines.length; i++) {
			if (!lines[i].trim().equals(stmt.trim()))
				continue;
			if (line >= 0)
				fail("'" + stmt + "' is on more than one line of\n" + pss);
			line = i + 1;
			col = lines[i].indexOf(stmt.trim());
		}
		if (line < 0)
			fail("'" + stmt + "' is on no line of\n" + pss);
		return at(msg, in, line, col);
	}

	/**
	 * Returns msg with the location line:col of the file in inserted after its tag.
	 *
	 * @param msg  the message, from "[" or from "PSS-ERROR: [" on
	 * @param in   the input file
	 * @param line the line, from 1
	 * @param col  the column, from 0
	 * @return the located message
	 */
	static String at(String msg, Path in, int line, int col) {
		int tag = msg.indexOf("] ");
		return msg.substring(0, tag + 2) + in + ":" + line + ":" + col + ": " + msg.substring(tag + 2);
	}
}
