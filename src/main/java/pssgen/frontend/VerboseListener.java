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
	 * The token types of the keywords that PSS 2.1, 3.0 and 3.1 added (PSS 3.1 Section
	 * 4.4, Table 3), which sources written for PSS 2.0 may use as names. They are read
	 * from the grammar rule reserved_keyword, so that the rule is the only list of them.
	 */
	private static final IntervalSet KEYWORDS = PSSParser._ATN.nextTokens(
		PSSParser._ATN.ruleToStartState[PSSParser.RULE_reserved_keyword]);

	/**
	 * The tokens besides the end of the file that end the scope of an element annotation
	 * (PSS 3.1 Section 7.13), see danglingAnnotation.
	 */
	private static final Set<String> SCOPE_ENDS = Set.of("}", "else");

	/**
	 * The tokens that start the next choice of a match or the next branch of a select.
	 * They end the scope of an annotation only when it is the whole body of the choice or
	 * branch before, that is, when it follows the ':'; anywhere else a syntax error at one
	 * of them is an error in the element or in the parameter list after the annotation.
	 */
	private static final Set<String> BRANCH_STARTS = Set.of("[", "(", "default");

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
		String dangling = danglingAnnotation(recognizer, offendingSymbol);
		if (dangling != null) {
			PSSMessage.Error("PSS 3.1 Section 7.13", dangling);
		}
		String where = this.filename + ':' + line + ':' + charPositionInLine + " : " + msg;
		String keyword = reservedKeyword(offendingSymbol);
		if (keyword != null) {
			where += "; '" + keyword + "' is a reserved keyword (PSS 3.1 Section 4.4)";
		}
		String stray = strayTerminator(recognizer, offendingSymbol);
		if (stray != null) {
			where += stray;
		}
		if (offendingSymbol instanceof Token && ((Token) offendingSymbol).getType() == PSSParser.APOSTROPHE) {
			where += "; an apostrophe starts a based number, [size]'[s]<base> <digits>, and nothing"
				+ " stands between the apostrophe, the s and the base format (PSS 3.1 Section 4.6.1)";
		}
		if (warn) {
			log.Warning("[SYNTAX] " + where + "; the character is ignored");
		} else {
			PSSMessage.Error("SYNTAX", where);
		}
	}

	/**
	 * The message of an element annotation that a syntax error at symbol finds without
	 * its element (PSS 3.1 Section 7.13), or null. An annotation without ';' is the prefix
	 * of the element that follows it, so one right before the end of its scope leaves the
	 * parser no alternative there: a '}', the end of the file, the 'else' after the branch
	 * of an if, or, for an annotation that is the whole body of a match choice or a select
	 * branch, the '[', '(' or 'default' that starts the next one. The parser may find that in a decision that starts further
	 * back, so the annotation is looked for in the tokens before symbol. Of several such
	 * annotations in a row the first is named.
	 */
	static String danglingAnnotation(Recognizer<?, ?> recognizer, Object symbol) {
		if (!(recognizer instanceof Parser) || !(symbol instanceof Token))
			return null;
		Token token = (Token) symbol;
		boolean branchStart = BRANCH_STARTS.contains(token.getText());
		if (token.getType() != Token.EOF && !SCOPE_ENDS.contains(token.getText()) && !branchStart)
			return null;
		TokenStream tokens = ((Parser) recognizer).getInputStream();
		int at = annotationBefore(tokens, token.getTokenIndex());
		if (at < 0)
			return null;
		for (int first = annotationBefore(tokens, at); first >= 0; first = annotationBefore(tokens, at))
			at = first;
		if (branchStart && (previous(tokens, at) < 0 || !text(tokens, previous(tokens, at)).equals(":")))
			return null;
		StringBuilder type = new StringBuilder();
		for (int i = next(tokens, at), depth = 0; depth > 0 || tokens.get(i).getType() == PSSParser.ID
				|| text(tokens, i).equals("::") || text(tokens, i).equals("<"); i = next(tokens, i)) {
			if (text(tokens, i).equals("<"))
				depth++;
			else if (text(tokens, i).equals(">"))
				depth--;
			type.append(text(tokens, i));
		}
		return new PSSUnsupportedScan.Finding(tokens.get(at), null,
			"annotation '@" + type + "' is not followed by an element in its scope").toString();
	}

	/**
	 * The tokens before the '{' of a block statement or an in-line constraint: the 'with' of
	 * a traversal, the ')' of an if or a loop head, 'else', the ':' of a match choice,
	 * 'sequence' and 'repeat', and, for a block in a block, the end of the statement before
	 * it or the '{' of the outer block.
	 */
	private static final Set<String> BLOCK_STARTS = Set.of("with", ")", "else", ":", "sequence", "repeat", ";", "{", "}");

	/**
	 * The hint for a syntax error at symbol that a ';' right after the '}' of a block
	 * statement or an in-line constraint explains, or null. Such a block ends at its '}'
	 * (PSS 3.1 Annex B: activity_stmt, procedural_stmt, constraint_set), so the ';' is an
	 * empty statement of its own. Where no statement may follow, as after a match choice
	 * or before the 'while' of a repeat-while, the parser stops at the ';'; after the body
	 * of an if it takes the ';' as the next statement and stops at the 'else'. A '}' that
	 * ends a declaration or an aggregate literal is no such block (BLOCK_STARTS).
	 */
	static String strayTerminator(Recognizer<?, ?> recognizer, Object symbol) {
		if (!(recognizer instanceof Parser) || !(symbol instanceof Token))
			return null;
		Token token = (Token) symbol;
		boolean atSemi = token.getText().equals(";");
		if (!atSemi && !token.getText().equals("else"))
			return null;
		TokenStream tokens = ((Parser) recognizer).getInputStream();
		int semi = atSemi ? token.getTokenIndex() : previous(tokens, token.getTokenIndex());
		int brace = semi < 0 ? -1 : previous(tokens, semi);
		if (brace < 0 || !text(tokens, semi).equals(";") || !text(tokens, brace).equals("}"))
			return null;
		int open = brace;
		for (int depth = 0; open >= 0; open = previous(tokens, open)) {
			if (text(tokens, open).equals("}"))
				depth++;
			else if (text(tokens, open).equals("{") && --depth == 0)
				break;
		}
		int before = open < 0 ? -1 : previous(tokens, open);
		if (before < 0 || !BLOCK_STARTS.contains(text(tokens, before)))
			return null;
		return atSemi ? "; the ';' after the '}' is an empty statement, which cannot stand here (PSS 3.1 Annex B)"
			: "; the ';' after the '}' is an empty statement, which ends the if before the 'else' (PSS 3.1 Annex B)";
	}

	/**
	 * The index of the '@' of the annotation that ends right before the token at index
	 * end, '@' type_identifier with an optional parameter list '{ .id = ... }', or -1.
	 * An element of the type may carry template parameter values '<...>'.
	 */
	private static int annotationBefore(TokenStream tokens, int end) {
		int i = previous(tokens, end);
		if (i >= 0 && text(tokens, i).equals("}")) {
			for (int depth = 0; i >= 0; i = previous(tokens, i)) {
				if (text(tokens, i).equals("}"))
					depth++;
				else if (text(tokens, i).equals("{") && --depth == 0)
					break;
			}
			if (i < 0 || !text(tokens, next(tokens, i)).equals("."))
				return -1;
			i = previous(tokens, i);
		}
		while (true) {
			i = beforeTemplateValues(tokens, i);
			if (i < 0 || tokens.get(i).getType() != PSSParser.ID)
				return -1;
			i = previous(tokens, i);
			if (i < 0 || !text(tokens, i).equals("::"))
				break;
			i = previous(tokens, i);
			if (i >= 0 && text(tokens, i).equals("@"))
				break;
		}
		return i >= 0 && text(tokens, i).equals("@") ? i : -1;
	}

	/**
	 * The index of the token before the template parameter values '<...>' that end at
	 * index i, or i when the token there is no '>'; -1 when no '<' matches.
	 */
	private static int beforeTemplateValues(TokenStream tokens, int i) {
		if (i < 0 || !text(tokens, i).equals(">"))
			return i;
		for (int depth = 0; i >= 0; i = previous(tokens, i)) {
			if (text(tokens, i).equals(">"))
				depth++;
			else if (text(tokens, i).equals("<") && --depth == 0)
				return previous(tokens, i);
		}
		return -1;
	}

	/** The index of the token on the default channel before index i, or -1. */
	private static int previous(TokenStream tokens, int i) {
		do {
			i--;
		} while (i >= 0 && tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL);
		return i;
	}

	/** The index of the token on the default channel after index i. */
	private static int next(TokenStream tokens, int i) {
		do {
			i++;
		} while (tokens.get(i).getChannel() != Token.DEFAULT_CHANNEL);
		return i;
	}

	private static String text(TokenStream tokens, int i) {
		return tokens.get(i).getText();
	}

	/** The keyword of KEYWORDS that the token symbol is, or null. */
	static String reservedKeyword(Object symbol) {
		if (!(symbol instanceof Token))
			return null;
		int type = ((Token) symbol).getType();
		if (!KEYWORDS.contains(type))
			return null;
		String literal = PSSParser.VOCABULARY.getLiteralName(type);
		return literal.substring(1, literal.length() - 1);
	}
}
