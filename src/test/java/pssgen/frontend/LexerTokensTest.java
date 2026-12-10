package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.Token;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import pssgen.parser.PSSLexer;

/**
 * The tokens of the PSS 3.1 lexical conventions (PSS 3.1 Clause 4): the keywords of
 * Table 3 (PSS 3.1 Section 4.4) and the floating-point constants, next to the integer
 * constants, ranges and comments they must not change; and the reserved-keyword suffix
 * that VerboseListener gives a syntax error at one of the keywords PSS 2.1, 3.0 and 3.1
 * added.
 */
class LexerTokensTest {

	/** the keywords that PSS 2.1, 3.0 and 3.1 added (PSS 3.1 Section 4.4, Table 3) */
	private static final String[] KEYWORDS = { "annotation", "atomic", "concat", "cover", "dist", "eventually",
		"float32", "float64", "monitor", "mutable", "numeric", "overlap", "pre_body", "randomize", "soft", "this",
		"yield" };

	static Stream<String> keywords() {
		return Arrays.stream(KEYWORDS);
	}

	/** the single token of text */
	private static Token token(String text) {
		PSSLexer lexer = new PSSLexer(CharStreams.fromString(text));
		lexer.removeErrorListeners();
		List<? extends Token> all = lexer.getAllTokens();
		assertEquals(1, all.size());
		return all.get(0);
	}

	/**
	 * the tokens of text on the default channel, without EOF: the lexer rule name of
	 * each, or the quoted literal of an implicit token
	 */
	private static List<String> tokens(String text) {
		PSSLexer lexer = new PSSLexer(CharStreams.fromString(text));
		lexer.removeErrorListeners();
		List<String> names = new ArrayList<>();
		for (Token t : lexer.getAllTokens()) {
			if (t.getChannel() != Token.DEFAULT_CHANNEL)
				continue;
			String name = PSSLexer.VOCABULARY.getSymbolicName(t.getType());
			names.add(name != null ? name : PSSLexer.VOCABULARY.getLiteralName(t.getType()));
		}
		return names;
	}

	/**
	 * '@' starts an annotation usage (PSS 3.1 Section 7.13); in a string or a target
	 * template it stays text.
	 */
	@Test
	void atSignIsATokenOutsideStrings() {
		assertEquals(List.of("'@'", "ID", "'{'", "'.'", "ID", "'='", "QUOTED_STRING", "'}'"), tokens("@desc_s {.desc = \"a@b\"}"));
		assertEquals(List.of("TRIPLE_QUOTED_STRING"), tokens("\"\"\"sw x1, @{{x}}\"\"\""));
	}

	@Test
	void rangeOfIntegersIsNoFloat() {
		assertEquals(List.of("DEC_NUMBER", "RANGE", "DEC_NUMBER"), tokens("1..5"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "1.5", "1_0.2_5", "1e-3", "2.5E+10", "0.5", "39e8" })
	void floatingPointConstantIsOneToken(String text) {
		assertEquals(List.of("FLOAT_NUMBER"), tokens(text));
	}

	@Test
	void pointWithoutFractionDigitsIsNoFloat() {
		assertEquals(List.of("DEC_NUMBER", "'.'", "ID"), tokens("1.e5"));
	}

	@Test
	void hexadecimalConstantWithDigitEIsNoFloat() {
		assertEquals(List.of("HEX_NUMBER"), tokens("0x1e5"));
		assertEquals(List.of("DEC_NUMBER", "BASED_HEX_LITERAL"), tokens("8'h1e5"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "'h F", "'sd\n12", "'b\t1", "'O  17" })
	void basedLiteralWithWhiteSpaceBeforeDigitsIsOneToken(String text) {
		assertEquals(1, tokens(text).size());
		assertTrue(tokens(text).get(0).startsWith("BASED_"));
	}

	@Test
	void signMarkerOfBasedLiteralIsSOnly() {
		assertEquals(List.of("DEC_NUMBER", "APOSTROPHE", "'|'", "ID"), tokens("8'|hF"));
	}

	@Test
	void apostropheSignAndBaseAreContiguous() {
		assertEquals(List.of("DEC_NUMBER", "APOSTROPHE", "ID"), tokens("8' hF"));
		assertEquals(List.of("DEC_NUMBER", "APOSTROPHE", "ID", "ID"), tokens("8's hF"));
	}

	@Test
	void colonBeforeCommentIsNoOperator() {
		assertEquals(List.of("ID", "'?'", "ID", "':'", "ID"), tokens("a ? b :/*c*/ d"));
	}

	@ParameterizedTest
	@MethodSource("keywords")
	void addedKeywordIsReserved(String word) {
		assertEquals(List.of("'" + word + "'"), tokens(word));
	}

	/** A syntax error at one of the keywords gets the reserved-keyword suffix. */
	@ParameterizedTest
	@MethodSource("keywords")
	void syntaxErrorAtAddedKeywordNamesIt(String word) {
		assertEquals(word, VerboseListener.reservedKeyword(token(word)));
	}

	/** A keyword of PSS 2.0 and an identifier get no reserved-keyword suffix. */
	@ParameterizedTest
	@ValueSource(strings = { "action", "init" })
	void syntaxErrorAtOtherWordHasNoSuffix(String word) {
		assertNull(VerboseListener.reservedKeyword(token(word)));
	}

	/** PSS 3.1 Table 3 does not list init, so it is an identifier. */
	@Test
	void initIsAnIdentifier() {
		assertEquals(List.of("ID"), tokens("init"));
	}
}
