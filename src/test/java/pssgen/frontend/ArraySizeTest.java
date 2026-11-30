package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.*;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.junit.jupiter.api.Test;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLiterals;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSModel;
import pssgen.parser.PSSLexer;
import pssgen.parser.PSSParser;

/**
 * The size of an array type is named when its expression is not built of literals and
 * operators only (PSSArrayModel.hasNamedSize): a size built of number literals and the
 * operators whose evaluation needs no context is evaluated without one, and a size with
 * a name, a qualified name or a call is not.
 */
class ArraySizeTest {

	/** The array type written as text, as the visitor builds it. */
	private static PSSArrayModel type(String text) {
		PSSParser parser = new PSSParser(new CommonTokenStream(new PSSLexer(CharStreams.fromString(text))));
		PSSGenVisitor visitor = new PSSGenVisitor(new PSSModel(""));
		PSSModel m = ((PSSGenVisitor.TypeSpec) visitor.visit(parser.data_type())).model;
		return (PSSArrayModel) m;
	}

	private static void literal(String size, int value) {
		PSSArrayModel a = type("array<int, " + size + ">");
		assertFalse(a.hasNamedSize(), size);
		assertEquals(value, a.getArraySize(), size);
	}

	private static void named(String size) {
		assertTrue(type("array<int, " + size + ">").hasNamedSize(), size);
	}

	/**
	 * An expression of a kind on the list whose value is not a number: it is built of
	 * literals and operators only, and prints as the given text, so it is the whole
	 * expression. As the size of an array it is an error, its value being no integer
	 * (tests/errors/array-size-bool-local).
	 */
	private static void notNamed(String size, String text) {
		PSSParser parser = new PSSParser(new CommonTokenStream(new PSSLexer(CharStreams.fromString(size))));
		PSSExpression e = (PSSExpression) new PSSGenVisitor(new PSSModel("")).visit(parser.constant_expression());
		assertTrue(PSSLiterals.only(e), size);
		assertEquals(text, e.getText(), size);
	}

	@Test
	void literalsAndOperatorsAreNotNamed() {
		literal("3", 3);
		literal("4'd3", 3);
		literal("0x3", 3);
		literal("2 + 1", 3);
		literal("(3)", 3);
		literal("((2) * (2))", 4);
		literal("7 - 4", 3);
		literal("9 / 3", 3);
		literal("7 % 4", 3);
		literal("12 >> 2", 3);
		literal("7 & 3", 3);
		literal("1 | 2", 3);
		literal("6 ^ 5", 3);
		literal("-(-3)", 3);
		literal("~(-4)", 3);
		literal("(int) 3", 3);
	}

	@Test
	void relationalEqualityLogicalAndInAreNotNamed() {
		notNamed("(2 < 3)", "2<3");
		notNamed("(2 <= 3)", "2<=3");
		notNamed("(3 > 2)", "3>2");
		notNamed("(3 >= 2)", "3>=2");
		notNamed("(2 == 2)", "2==2");
		notNamed("(2 != 3)", "2!=3");
		notNamed("(1 && 1)", "1&&1");
		notNamed("(0 || 1)", "0||1");
		notNamed("(!0)", "!0");
		notNamed("(2 in [1..3])", "2 in [ 1..3 ]");
		notNamed("(2 in [1, 4..5])", "2 in [ 1, 4..5 ]");
	}

	@Test
	void namesAndCallsAreNamed() {
		named("N");
		named("N + 1");
		named("(N)");
		named("2 * N");
		named("p::N");
		named("N * q::M");
		named("f()");
		named("p::f(1) + 1");
		named("-N");
		named("(int) N");
	}

	/**
	 * Not on the list: the evaluation of a left shift reads the context, '**' has no
	 * evaluation, and the evaluation of a cast of an operand other than a literal stops
	 * unless the operand reads an instance.
	 */
	@Test
	void operatorsOffTheListAreNamed() {
		named("1 << 2");
		named("2 ** 2");
		named("(int) (2 + 1)");
	}

	@Test
	void anElementTypeDoesNotMakeTheSizeNamed() {
		PSSArrayModel a = type("array<array<int, N>, 3>");
		assertFalse(a.hasNamedSize());
		assertTrue(((PSSArrayModel) a.getElementTypeModel()).hasNamedSize());
	}

	@Test
	void nothingIsNotLiteral() {
		assertFalse(PSSLiterals.only(null));
	}
}
