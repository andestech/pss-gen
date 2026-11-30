package pssgen.frontend;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.util.List;

import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.junit.jupiter.api.Test;

import pssgen.expr.DomainItems;
import pssgen.expr.PSSAddExpression;
import pssgen.expr.PSSDomainBoundExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSGreaterEqualExpression;
import pssgen.expr.PSSLessEqualExpression;
import pssgen.expr.PSSOpenRangeValueExpression;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.expr.PSSUnaryMinusExpression;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.parser.PSSLexer;
import pssgen.parser.PSSParser;

/**
 * PSS 3.1 Section 7.2.1 d) in the domain of an integer type: each value and range bound
 * as written is evaluated as a self-determined expression (a PSSDomainBoundExpression
 * around it, unless it is a form whose value is the same without one or one that holds
 * a part-select whose bounds are not literals), the bounds of the type that stand for an
 * open end are not, and the type of a domain without 0 that is built of integer literals
 * starts its instances with the smallest value of the domain.
 */
class DomainBoundTest {

	private static PSSParser parser(String text) {
		return new PSSParser(new CommonTokenStream(new PSSLexer(CharStreams.fromString(text))));
	}

	private static PSSGenVisitor.TypeSpec type(String text) {
		PSSGenVisitor v = new PSSGenVisitor(new PSSModel(""));
		return (PSSGenVisitor.TypeSpec) v.visit(parser(text).integer_type());
	}

	private static List<PSSOpenRangeValueExpression> items(PSSGenVisitor.TypeSpec t) {
		return t.ranges.getList();
	}

	/** The text of the expression text as the visitor builds it. */
	private static String textOf(String text) {
		PSSGenVisitor v = new PSSGenVisitor(new PSSModel(""));
		return ((PSSExpression) v.visit(parser(text).constant_expression())).getText();
	}

	private static void assertNode(String text, PSSExpression bound) {
		assertSame(PSSDomainBoundExpression.class, bound.getClass());
		assertEquals(textOf(text), DomainItems.inner(bound).getText());
	}

	private static BigInteger initial(String text) {
		return ((PSSIntModel) type(text).model).getInitial();
	}

	/**
	 * A single value, both bounds of a range and the bound of each open end are in a node
	 * when they are of another form than those literalBoundsAreNotInANode and
	 * nonLiteralPartSelectsAreNotInANode show.
	 */
	@Test
	void everyBoundOfAnotherFormIsInANode() {
		PSSGenVisitor.TypeSpec single = type("bit[8] in [4'hF + 4'h1]");
		assertNode("4'hF + 4'h1", DomainItems.begin(items(single).get(0)));
		assertNull(DomainItems.end(items(single).get(0)));

		PSSGenVisitor.TypeSpec range = type("bit[8] in [4'h1 + 4'h1..4'hF + 4'h1]");
		assertNode("4'h1 + 4'h1", DomainItems.begin(items(range).get(0)));
		assertNode("4'hF + 4'h1", DomainItems.end(items(range).get(0)));

		PSSGenVisitor.TypeSpec from = type("bit[8] in [4'h1 + 4'h1..]");
		assertNull(from.ranges);
		assertSame(PSSGreaterEqualExpression.class, from.open_ended.get(0).getClass());
		assertNode("4'h1 + 4'h1", DomainItems.openBound(from.open_ended.get(0)));

		PSSGenVisitor.TypeSpec to = type("bit[8] in [..4'h1 + 4'h1]");
		assertSame(PSSLessEqualExpression.class, to.open_ended.get(0).getClass());
		assertNode("4'h1 + 4'h1", DomainItems.openBound(to.open_ended.get(0)));
	}

	/**
	 * In a domain that mixes items with an open end, the open end becomes the bound of the
	 * type, a literal outside any node; the bound as written is in a node.
	 */
	@Test
	void theBoundOfTheTypeIsNotInANode() {
		PSSGenVisitor.TypeSpec t = type("bit[8] in [7, 4'h1 + 4'h1.., ..4'h3 + 4'h1]");
		assertTrue(t.open_ended.isEmpty());
		assertEquals(3, items(t).size());
		assertSame(PSSPrimaryExpression.class, DomainItems.begin(items(t).get(0)).getClass());
		assertNode("4'h1 + 4'h1", DomainItems.begin(items(t).get(1)));
		assertSame(PSSPrimaryExpression.class, DomainItems.end(items(t).get(1)).getClass());
		assertEquals("255", DomainItems.end(items(t).get(1)).getText());
		assertSame(PSSPrimaryExpression.class, DomainItems.begin(items(t).get(2)).getClass());
		assertEquals("0", DomainItems.begin(items(t).get(2)).getText());
		assertNode("4'h3 + 4'h1", DomainItems.end(items(t).get(2)));
	}

	/** A literal and the negation of a signed literal stay as they are written. */
	@Test
	void literalBoundsAreNotInANode() {
		PSSGenVisitor.TypeSpec t = type("int in [-5..5, 7, -4'sd3..]");
		assertSame(PSSUnaryMinusExpression.class, DomainItems.begin(items(t).get(0)).getClass());
		assertSame(PSSPrimaryExpression.class, DomainItems.end(items(t).get(0)).getClass());
		assertSame(PSSPrimaryExpression.class, DomainItems.begin(items(t).get(1)).getClass());
		assertSame(PSSUnaryMinusExpression.class, DomainItems.begin(items(t).get(2)).getClass());
		for (String text : List.of("bit[1] in [0..1]", "bit[4] in [0..15]", "bit in [0..1]")) {
			PSSGenVisitor.TypeSpec d = type(text);
			PSSOpenRangeValueExpression item = items(d).get(0);
			assertSame(PSSPrimaryExpression.class, DomainItems.begin(item).getClass(), text);
			assertSame(PSSPrimaryExpression.class, DomainItems.end(item).getClass(), text);
			assertNull(((PSSIntModel) d.model).getInitial(), text);
		}
		assertNode("-0x5", DomainItems.begin(items(type("bit[8] in [-0x5]")).get(0)));
	}

	/**
	 * A bound with a part-select whose bound is not built of literals, operators and
	 * plain paths (here one with '<<') stays as it is written; one whose part-select
	 * bounds are literals or name a constant is in a node.
	 */
	@Test
	void partSelectsWithABoundThatIsNotPlainAreNotInANode() {
		PSSGenVisitor.TypeSpec t = type(
			"bit[8] in [p::W[1 << 1:0] + 4'h1, p::W[3:0] + 4'h1, p::W[p::K:0] + 4'h1]");
		assertSame(PSSAddExpression.class, DomainItems.begin(items(t).get(0)).getClass());
		assertNode("p::W[3:0] + 4'h1", DomainItems.begin(items(t).get(1)));
		assertNode("p::W[p::K:0] + 4'h1", DomainItems.begin(items(t).get(2)));
		PSSGenVisitor.TypeSpec from = type("bit[8] in [p::W[1 << 1:0] + 4'h1..]");
		PSSExpression open = DomainItems.openBound(from.open_ended.get(0));
		assertSame(PSSAddExpression.class, open.getClass());
	}

	/**
	 * The default of the type: the examples of PSS 3.1 Section 7.2.2 and the domain taken
	 * with the values of the type.
	 */
	@Test
	void theTypeStoresTheSmallestValueOfADomainWithout0() {
		assertEquals(BigInteger.valueOf(1), initial("bit[5] in [1, 2, 4]"));
		assertEquals(BigInteger.valueOf(10), initial("bit[5] in [10..]"));
		assertNull(initial("int in [-10..5]"));
		assertEquals(BigInteger.valueOf(-10), initial("int in [-10..-5]"));
		assertEquals(BigInteger.valueOf(-16), initial("int[5] in [..-5]"));
		assertEquals(BigInteger.valueOf(5), initial("bit[8] in [300.., 5]"));
		assertEquals(BigInteger.valueOf(2), initial("bit[4] in [4'hF + 4'h3..]"));
		assertEquals(BigInteger.valueOf(-8), initial("int[4] in [-20..-3]"));
		assertEquals(BigInteger.valueOf(3), initial("bit[4] in [7, 3]"));
		assertEquals(BigInteger.valueOf(9), initial("bit[4] in [5..3, 9]"));
		assertNull(initial("bit[4] in [20..]"));
		assertNull(initial("bit[5] in [p::K..]"));
		assertNull(initial("bit[5] in [1, p::K + 1]"));
		assertNull(initial("bit[8] in [20 / 2..]"));
		assertNull(initial("bit[8]"));
		for (int w : new int[] { 65, 66, 128 }) {
			BigInteger min = BigInteger.ONE.shiftLeft(w - 1).negate();
			BigInteger five = BigInteger.valueOf(5);
			assertEquals(five, initial("bit[" + w + "] in [5.., 9]"), "bit " + w);
			assertEquals(five, initial("int[" + w + "] in [5.., 9]"), "int " + w);
			assertEquals(min, initial("int[" + w + "] in [..-5, 3]"), "int " + w);
			assertNull(initial("bit[" + w + "] in [..2, 3]"), "bit " + w);
		}
	}

	/** An instance of the type starts with its default, random or not. */
	@Test
	void anInstanceStartsWithTheDefault() {
		PSSIntModel m = (PSSIntModel) type("int[5] in [..-5]").model;
		assertEquals(BigInteger.valueOf(-16), m.declInst("v", false).toVal().toBigInteger());
		assertEquals(BigInteger.valueOf(-16), m.declInst("v", true).toVal().toBigInteger());
		PSSIntModel z = (PSSIntModel) type("int in [-10..5]").model;
		assertEquals(BigInteger.ZERO, z.declInst("v", false).toVal().toBigInteger());
	}
}
