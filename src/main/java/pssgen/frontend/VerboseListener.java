package pssgen.frontend;

import org.antlr.v4.runtime.*;
import org.antlr.v4.runtime.misc.IntervalSet;
import org.antlr.v4.runtime.tree.*;
import java.util.*;

import pssgen.parser.PSSParser;
import pssgen.util.PSSLog;
import pssgen.util.PSSMessage;

public class VerboseListener extends BaseErrorListener {
	/**
	 * The token types of the keywords that PSS 2.1 and 3.0 added (PSS 3.0 Section 4.4,
	 * Table 3), which sources written for PSS 2.0 may use as names. They are read from
	 * the grammar rule reserved_keyword_3_0, so that the rule is the only list of them.
	 */
	private static final IntervalSet KEYWORDS_3_0 = PSSParser._ATN.nextTokens(
		PSSParser._ATN.ruleToStartState[PSSParser.RULE_reserved_keyword_3_0]);

	private final String filename;

	/** true: report a PSS-WARNING and let the recognizer continue */
	private final boolean warn;

	/** where the PSS-WARNINGs go */
	private final PSSLog log;

	public VerboseListener(String filename, PSSLog log) {
		this(filename, false, log);
	}

	private VerboseListener(String filename, boolean warn, PSSLog log) {
		this.filename = filename;
		this.warn = warn;
		this.log = log;
	}

	/** A listener that reports each error as a PSS-WARNING instead of a PSS-ERROR. */
	public static VerboseListener warning(String filename, PSSLog log) {
		return new VerboseListener(filename, true, log);
	}

	@Override
	public void syntaxError(Recognizer<?, ?> recognizer,
		Object offendingSymbol,
		int line, int charPositionInLine,
		String msg,
		RecognitionException e)
	{
		//List<String> stack = ((Parser)recognizer).getRuleInvocationStack();
		//Collections.reverse(stack);
		//System.err.println("rule stack: "+stack);
		String where = this.filename + ':' + line + ':' + charPositionInLine + " : " + msg;
		String keyword = keyword3_0(offendingSymbol);
		if (keyword != null) {
			where += "; '" + keyword + "' is a reserved keyword (PSS 3.0 Section 4.4)";
		}
		if (warn) {
			log.Warning("[SYNTAX] " + where + "; the character is ignored");
		} else {
			PSSMessage.Error("SYNTAX", where);
		}
	}

	/** The keyword of KEYWORDS_3_0 that the token symbol is, or null. */
	static String keyword3_0(Object symbol) {
		if (!(symbol instanceof Token))
			return null;
		int type = ((Token) symbol).getType();
		if (!KEYWORDS_3_0.contains(type))
			return null;
		String literal = PSSParser.VOCABULARY.getLiteralName(type);
		return literal.substring(1, literal.length() - 1);
	}
}
