package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.function.Predicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.model.PSSIntModel;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * PSS 3.1 Section 7.2.1 d): a value or range bound of a domain is evaluated as a
 * self-determined expression (PSSDomainBoundExpression), and the default value of a
 * domain without 0 is its smallest value (PSSDomainBoundExpression.smallestWithoutZero).
 */
class PSSDomainBoundExpressionTest {

	@TempDir
	Path tmp;

	private TypedFixture f;

	private static final Predicate<PSSInst> NONE = v -> false;

	@BeforeEach
	void setUp() throws Exception {
		f = new TypedFixture(tmp);
		f.set("a4", 15);
		f.set("b4", 1);
		f.set("i3", -4);
		f.set("x8", 200);
	}

	private static PSSExpression bound(String text) {
		return PSSDomainBoundExpression.of(TypedFixture.expr(text));
	}

	private static BigInteger big(long v) {
		return BigInteger.valueOf(v);
	}

	/** The bound is evaluated at its own type, bit[4] for 4'hF + 4'h1 and for a4 + b4. */
	@Test
	void evalIsTheValueAtTheTypeOfTheBound() {
		PSSExpression e = bound("4'hF + 4'h1");
		assertSame(PSSDomainBoundExpression.class, e.getClass());
		assertEquals(big(0), e.eval(null).toBigInteger());
		assertEquals(big(16), ((PSSDomainBoundExpression) e).bound().eval(null).toBigInteger());
		assertEquals(big(0), bound("a4 + b4").eval(f.root).toBigInteger());
		assertEquals(big(16), TypedFixture.expr("a4 + b4").eval(f.root).toBigInteger());
		assertEquals(big(72), bound("(x8 + x8) >> 1").eval(f.root).toBigInteger());
		assertEquals(big(200), TypedFixture.expr("(x8 + x8) >> 1").eval(f.root).toBigInteger());
	}

	/**
	 * A bound that has no integer type is evaluated by eval: a Boolean value stays one,
	 * and the operands of a comparison are not evaluated at their larger type, as evalAt
	 * evaluates them (4'hF + 4'h1 is 16, not 0 at bit[4]).
	 */
	@Test
	void aBoundOfAnotherTypeIsEvaluatedByEval() {
		PSSExpression e = bound("1 < 2");
		assertSame(PSSDomainBoundExpression.class, e.getClass());
		PSSVal v = e.eval(null);
		assertTrue(v instanceof PSSBoolVal);
		assertTrue(v.toBool());
		PSSExpression c = bound("4'hF + 4'h1 == 4'h0");
		assertSame(PSSDomainBoundExpression.class, c.getClass());
		assertTrue(DomainItems.inner(c).evalAt(null, PSSExprType.BOOL).toBool());
		assertFalse(c.eval(null).toBool());
		PSSExpression b = bound("b");
		assertSame(PSSDomainBoundExpression.class, b.getClass());
		f.set("b", PSSBoolVal.TRUE);
		assertTrue(b.eval(f.root) instanceof PSSBoolVal);
		assertTrue(b.eval(f.root).toBool());
	}

	/**
	 * A bound that holds, at any depth, a part-select with a bound that is not plain (here
	 * one that calls a function) is not put in a node: as an operand, under a cast, in a
	 * call argument, in a subscript and as an operand of 'in'. One whose part-select
	 * bounds are built of literals, operators and plain paths, to a static constant or to
	 * a field, is. A bound with a node of a class the test does not know, as a subclass of
	 * a known class, is not put in a node either.
	 */
	@Test
	void aPartSelectWithABoundOfAnotherFormIsNotInANode() {
		for (String text : List.of("x8[3:0] + 4'h1", "p::M + 4'h1",
				"x8[(4'hF + 4'h1) >> 1:0] + 1", "p::pf(x8[3:0] + 4'h1)", "fixed[x8[1:1]] + 1",
				"x8[p::K:0] + 4'h1", "x8[3:p::K] + 4'h1", "x8[p::M - 12:0] + 4'h1", "-x8[a4:0]")) {
			assertSame(PSSDomainBoundExpression.class, bound(text).getClass(), text);
		}
		for (String text : List.of("x8[p::pf(1):0] + 4'h1", "x8[3:p::pf(1)] + 4'h1",
				"(bit[8]) (x8[p::pf(1):0] + 4'h1)", "p::pf(x8[p::pf(1):0] + 4'h1)",
				"fixed[x8[p::pf(1):0]] + 1", "(x8[p::pf(1):0] in [1]) + 1", "-x8[fixed[0].f4:0]",
				"x8[1 << 1:0] + 4'h1")) {
			PSSExpression e = TypedFixture.expr(text);
			assertSame(e, PSSDomainBoundExpression.of(e), text);
		}
		PSSAddExpression known = (PSSAddExpression) TypedFixture.expr("x8 + 1");
		PSSExpression unknown = new PSSAddExpression(known.m_left, known.m_right) {
		};
		assertTrue(PSSDomainBoundExpression.partSelectsOfPlainBounds(known));
		assertFalse(PSSDomainBoundExpression.partSelectsOfPlainBounds(unknown));
		assertSame(unknown, PSSDomainBoundExpression.of(unknown));
	}

	/**
	 * A part-select with a bound that is not plain leaves the bound
	 * without a node under each of these parts: either operand of each binary operator and
	 * the operand of each unary one; the operand of a cast; either side of 'in'; an item
	 * of a range list, either end of a range and an item of a value list literal; an
	 * argument of a call and a subscript on an element of a path that is not the first,
	 * and on one that is not the last; the msb and the lsb of the part-select itself. A
	 * map literal and a domain bound node in a bound leave it without a node too. The
	 * parts of a PSSFunctionCallExpression are not among these: only a call statement
	 * builds one, and a bound holds none.
	 */
	@Test
	void aPartSelectWithABoundOfAnotherFormUnderAnOperandItemOrPathPartIsNotInANode() {
		String ps = "x8[p::pf(1):0]";
		List<String> texts = new ArrayList<String>();
		for (String op : List.of("+", "-", "*", "/", "%", ">>", "&", "|", "^", "&&", "||", "<",
				"<=", ">", ">=", "==", "!=", "<<", "**")) {
			texts.add(ps + " " + op + " 1");
			texts.add("1 " + op + " " + ps);
		}
		for (String op : List.of("-", "~", "!"))
			texts.add(op + ps);
		texts.addAll(List.of("(bit[8]) " + ps, "(" + ps + " in [1]) + 1",
			"(1 in [" + ps + "]) + 1", "(1 in [2, " + ps + "..9]) + 1",
			"(1 in [1.." + ps + "]) + 1", "(1 in {2, " + ps + "}) + 1", "{2, " + ps + "}",
			"p::pf(" + ps + ")", "comp.cf(" + ps + ")", "comp.sa(" + ps + ").f4",
			"st.arr3[" + ps + "]", "fixed[" + ps + "].f4", "x8[3:p::pf(1)]", ps));
		for (String text : texts) {
			PSSExpression e = TypedFixture.expr(text);
			assertTrue(PSSDomainBoundExpression.knownClasses().contains(e.getClass()), text);
			assertSame(e, PSSDomainBoundExpression.of(e), text);
		}
		PSSExpression map = TypedFixture.expr("{1: 2}");
		assertSame(PSSMapExpression.class, map.getClass());
		assertSame(map, PSSDomainBoundExpression.of(map));
		PSSExpression node = bound("x8 + 1");
		assertSame(PSSDomainBoundExpression.class, node.getClass());
		PSSExpression outer = new PSSAddExpression(node, TypedFixture.expr("1"));
		assertSame(outer, PSSDomainBoundExpression.of(outer));
	}

	/** Every expression class of pssgen.expr is one the test of part-selects knows. */
	@Test
	void everyExpressionClassIsKnownToThePartSelectTest() throws Exception {
		Path dir = Path.of(PSSExpression.class.getProtectionDomain().getCodeSource().getLocation()
			.toURI()).resolve("pssgen/expr");
		Set<String> classes = new TreeSet<String>();
		try (Stream<Path> files = Files.list(dir)) {
			List<String> names = files.map(p -> p.getFileName().toString())
				.collect(Collectors.toList());
			for (String n : names) {
				if (!n.endsWith(".class") || n.contains("$"))
					continue;
				Class<?> k = Class.forName("pssgen.expr." + n.substring(0, n.length() - 6));
				if (PSSExpression.class.isAssignableFrom(k) && k != PSSExpression.class
						&& !Modifier.isAbstract(k.getModifiers()))
					classes.add(k.getName());
			}
		}
		Set<String> known = PSSDomainBoundExpression.knownClasses().stream().map(Class::getName)
			.collect(Collectors.toCollection(TreeSet::new));
		assertEquals(classes, known);
	}

	/** The queries a constraint and the solver make of a bound are the bound's. */
	@Test
	void queriesAreTheBounds() {
		PSSExpression inner = TypedFixture.expr("x8");
		PSSExpression e = PSSDomainBoundExpression.of(inner);
		assertSame(PSSDomainBoundExpression.class, e.getClass());
		assertEquals("x8", e.bareName());
		assertEquals(inner.getText(), e.getText());
		assertEquals(inner.hashCode(), e.hashCode());
		assertSame(f.field("x8"), e.plainInst(f.root));
		assertSame(f.field("x8"), e.fieldInst(f.root));
		assertSame(f.field("x8"), e.getInst(f.root));
		assertEquals(List.of(f.field("x8")), e.getInsts(f.root));
		assertFalse(e.isRandomable(f.root));
		f.root.addInst(new PSSIntModel(8, false).declInst("r8", true));
		PSSExpression rand = TypedFixture.expr("r8");
		assertTrue(rand.isRandomable(f.root));
		assertTrue(PSSDomainBoundExpression.of(rand).isRandomable(f.root));
		((PSSRefPathExpression) inner).getRefPath().setSource("t.pss:3:7: ", "x8");
		assertEquals("t.pss:3:7: ", inner.where());
		assertEquals(inner.where(), e.where());
		assertNull(bound("x8 + 1").bareName());
		assertNotNull(bound("comp").compOperand(f.root));
		Object comp = TypedFixture.expr("comp").compOperand(f.root);
		assertSame(comp, bound("comp").compOperand(f.root));
	}

	/**
	 * Not put in a node: a literal, and a unary '-' of an integer literal of a signed type
	 * whose value is not negative; their value at their own type is the value of eval.
	 */
	@Test
	void literalsAreNotWrapped() {
		for (String text : List.of("5", "0", "4'hF", "0xFFFFFFFF", "true", "\"s\"", "-5", "-(5)",
				"-4'sd7", "-'sd3", "-36893488147419103231", "-0")) {
			PSSExpression e = TypedFixture.expr(text);
			assertSame(e, PSSDomainBoundExpression.of(e), text);
			assertEquals(e.eval(null).getText(), PSSTyped.value(e, null).getText(), text);
		}
		for (String text : List.of("-0x5", "-4'h5", "-4'sd8", "-(-5)", "~5", "5 + 0", "(5)+0", "x8",
				"p::M", "p::pf(1)", "-x8", "1 < 2", "5 >> 0")) {
			assertSame(PSSDomainBoundExpression.class, bound(text).getClass(), text);
		}
		assertEquals(big(-5), TypedFixture.expr("-0x5").eval(null).toBigInteger());
		BigInteger m5 = BigInteger.ONE.shiftLeft(65).subtract(big(5));
		assertEquals(m5, bound("-0x5").eval(null).toBigInteger());
		assertEquals(big(8), TypedFixture.expr("-4'sd8").eval(null).toBigInteger());
		assertEquals(big(-8), bound("-4'sd8").eval(null).toBigInteger());
	}

	private BigInteger constantOf(PSSExpression e) {
		return PSSLinear.of(e, f.root, NONE).constant();
	}

	/**
	 * The form PSSLinear gives for a bound node is the constant eval of the node gives: the
	 * leaves are extended to the type of the bound before the fold (a signed leaf under an
	 * unsigned type is zero-extended), and the fold is wrapped to it.
	 */
	@Test
	void theLinearConstantIsEval() {
		f.set("b8", 10);
		TypedFixture.expr("ar4[0]").getInst(f.root).assign(new PSSIntVal(big(-4)));
		for (String text : List.of("a4 + b4", "-a4", "a4 * 3", "a4 - b4 - 15", "i3 + i3", "x8 + x8",
				"p::M + 4'h1", "p::pf(200) + p::pf(100)", "iy32 + 1", "b4", "i3 + x8", "ar4[0] + b8",
				"4'sd12 + 8'd10", "-i3 * 2 + x8", "x8 - i3", "s8 + 4'sd12")) {
			PSSExpression e = bound(text);
			assertSame(PSSDomainBoundExpression.class, e.getClass(), text);
			PSSLinear l = PSSLinear.of(e, f.root, NONE);
			assertNotNull(l, text);
			assertTrue(l.terms().isEmpty(), text);
			assertEquals(e.eval(f.root).toBigInteger(), l.constant(), text);
		}
		assertEquals(big(0), constantOf(bound("a4 + b4")));
		assertEquals(big(16), constantOf(TypedFixture.expr("a4 + b4")));
		assertEquals(big(1), constantOf(bound("-a4")));
		assertEquals(big(0), constantOf(bound("i3 + i3")));
		assertEquals(big(44), constantOf(bound("p::pf(200) + p::pf(100)")));
		assertEquals(big(300), constantOf(TypedFixture.expr("p::pf(200) + p::pf(100)")));
		assertEquals(big(204), constantOf(bound("i3 + x8")));
		assertEquals(big(196), constantOf(TypedFixture.expr("i3 + x8")));
		assertEquals(big(22), constantOf(bound("ar4[0] + b8")));
		assertEquals(big(6), constantOf(TypedFixture.expr("ar4[0] + b8")));
		assertEquals(big(22), constantOf(bound("4'sd12 + 8'd10")));
	}

	/**
	 * A leaf is extended from its own type to the type of the bound: a signed leaf is
	 * sign-extended under a signed type and zero-extended under an unsigned one, an
	 * unsigned leaf zero-extended under either; a leaf without an integer value or type
	 * gives none.
	 */
	@Test
	void aLeafIsExtendedToTheTypeOfTheBound() {
		PSSExprType int8 = PSSExprType.of(8, true);
		PSSExprType bit8 = PSSExprType.of(8, false);
		PSSExpression i3 = TypedFixture.expr("i3");
		PSSExpression b4 = TypedFixture.expr("b4");
		PSSVal m4 = new PSSIntVal(big(-4));
		assertEquals(big(-4), PSSDomainBoundExpression.operand(i3, m4, f.root, int8));
		assertEquals(big(4), PSSDomainBoundExpression.operand(i3, m4, f.root, bit8));
		PSSVal v15 = new PSSIntVal(big(15));
		assertEquals(big(15), PSSDomainBoundExpression.operand(b4, v15, f.root, int8));
		assertEquals(big(15), PSSDomainBoundExpression.operand(b4, v15, f.root, bit8));
		PSSExpression b = TypedFixture.expr("b");
		assertNull(PSSDomainBoundExpression.operand(b, PSSBoolVal.TRUE, f.root, int8));
		assertNull(PSSDomainBoundExpression.operand(b4, PSSBoolVal.TRUE, f.root, int8));
	}

	/**
	 * No form for a bound node of an integer type whose fold has a variable, as the value
	 * at the type of the bound is the fold wrapped, the bound without a node keeping its
	 * form; none for an operator or a cast PSSLinear does not fold either.
	 */
	@Test
	void anIntegerBoundNodeWithAVariableOrAnUnfoldedOperatorHasNoForm() {
		for (String text : List.of("a4 + b4", "a4 >> 1", "(bit[8]) p::pf(1)"))
			assertTrue(DomainItems.inner(bound(text)).selfType(f.root).isInt(), text);
		PSSInst a4 = f.field("a4");
		assertNull(PSSLinear.of(bound("a4 + b4"), f.root, i -> i == a4));
		PSSLinear u = PSSLinear.of(TypedFixture.expr("a4 + b4"), f.root, i -> i == a4);
		assertEquals(1, u.terms().size());
		assertNull(PSSLinear.of(bound("a4 >> 1"), f.root, NONE));
		assertNull(PSSLinear.of(bound("(bit[8]) p::pf(1)"), f.root, NONE));
	}

	/**
	 * A bound node whose type is not an integer type has the form PSSLinear.of gives its
	 * bound without a node: a Boolean field counts 1 for true, a Boolean variable is a
	 * term, and a field that holds its values as given, which has no declared type, counts
	 * with the value it holds. The forms of 2 + b, b - 2 and b * 3, with b a value and with
	 * b a variable, are those of the bounds without a node. Eval of such a bound can differ
	 * from its form: a Boolean value that receives '+', '-' or '*' keeps the low bit of the
	 * result (PSSBoolVal).
	 */
	@Test
	void aBoundNodeWithoutAnIntegerTypeHasTheFormOfItsBound() {
		f.set("b", PSSBoolVal.TRUE);
		PSSExpression b = bound("b");
		assertSame(PSSDomainBoundExpression.class, b.getClass());
		assertFalse(DomainItems.inner(b).selfType(f.root).isInt());
		PSSLinear l = PSSLinear.of(b, f.root, NONE);
		assertTrue(l.terms().isEmpty());
		assertEquals(big(1), l.constant());
		PSSInst bi = f.field("b");
		PSSExpression b2 = bound("b + 2");
		assertSame(PSSDomainBoundExpression.class, b2.getClass());
		assertFalse(DomainItems.inner(b2).selfType(f.root).isInt());
		PSSLinear v = PSSLinear.of(b2, f.root, i -> i == bi);
		assertEquals(Map.of(bi, BigInteger.ONE), v.terms());
		assertEquals(big(2), v.constant());
		assertEquals(big(3), b2.eval(f.root).toBigInteger());
		Object[][] rows = {
			{"2 + b", big(3), big(1), big(2)},
			{"b - 2", big(-1), big(1), big(-2)},
			{"b * 3", big(3), big(3), big(0)},
		};
		for (Object[] row : rows) {
			String text = (String) row[0];
			PSSExpression node = bound(text);
			assertSame(PSSDomainBoundExpression.class, node.getClass(), text);
			assertFalse(DomainItems.inner(node).selfType(f.root).isInt(), text);
			PSSExpression bare = TypedFixture.expr(text);
			PSSLinear nv = PSSLinear.of(node, f.root, NONE);
			PSSLinear bv = PSSLinear.of(bare, f.root, NONE);
			assertEquals(bv.terms(), nv.terms(), text);
			assertEquals(bv.constant(), nv.constant(), text);
			assertTrue(nv.terms().isEmpty(), text);
			assertEquals(row[1], nv.constant(), text);
			PSSLinear nt = PSSLinear.of(node, f.root, i -> i == bi);
			PSSLinear bt = PSSLinear.of(bare, f.root, i -> i == bi);
			assertEquals(bt.terms(), nt.terms(), text);
			assertEquals(bt.constant(), nt.constant(), text);
			assertEquals(Map.of(bi, row[2]), nt.terms(), text);
			assertEquals(row[3], nt.constant(), text);
		}
		PSSIntInst g = new PSSIntInst("g8", false, 8, true);
		g.holdValuesAsGiven();
		f.root.addInst(g);
		g.assign(new PSSIntVal(big(300)));
		PSSExpression e = bound("g8 + 4'h1");
		assertSame(PSSDomainBoundExpression.class, e.getClass());
		assertFalse(DomainItems.inner(e).selfType(f.root).isInt());
		assertEquals(big(301), e.eval(f.root).toBigInteger());
		PSSLinear c = PSSLinear.of(e, f.root, NONE);
		assertTrue(c.terms().isEmpty());
		assertEquals(big(301), c.constant());
		PSSLinear t = PSSLinear.of(e, f.root, i -> i == g);
		assertEquals(Map.of(g, BigInteger.ONE), t.terms());
		assertEquals(big(1), t.constant());
	}

	/** The paths of a bound node are those of the bound. */
	@Test
	void pathReadsAreTheBounds() {
		PSSExpression inner = TypedFixture.expr("a4 + fixed[b4]");
		List<PSSExpression> paths = PSSPathReads.paths(PSSDomainBoundExpression.of(inner));
		assertNotNull(paths);
		assertEquals(PSSPathReads.paths(inner), paths);
		assertTrue(PSSPathReads.closed(inner));
		assertTrue(PSSPathReads.closed(PSSDomainBoundExpression.of(inner)));
		assertFalse(PSSPathReads.closed(TypedFixture.expr("x8 + x8 ** 2")));
		assertFalse(PSSPathReads.closed(bound("x8 + x8 ** 2")));
		assertNull(PSSPathReads.paths(bound("p::pf(1)")));
	}

	private static PSSOpenRangeListExpression ranges(String... items) {
		PSSOpenRangeListExpression l = new PSSOpenRangeListExpression();
		for (String item : items) {
			int dots = item.indexOf("..");
			if (dots < 0)
				l.addOpenRangeValueExpression(new PSSOpenRangeValueExpression(bound(item)));
			else
				l.addOpenRangeValueExpression(new PSSOpenRangeValueExpression(
					bound(item.substring(0, dots)), bound(item.substring(dots + 2))));
		}
		return l;
	}

	private static BigInteger smallest(PSSOpenRangeListExpression r, List<PSSExpression> open,
			int width, boolean s) {
		return PSSDomainBoundExpression.smallestWithoutZero(r, open, width, s);
	}

	/** The open-ended item text.. as the visitor builds it. */
	private static List<PSSExpression> from(String text) {
		return List.of(new PSSGreaterEqualExpression(null, bound(text)));
	}

	/** The open-ended item ..text as the visitor builds it. */
	private static List<PSSExpression> to(String text) {
		return List.of(new PSSLessEqualExpression(null, bound(text)));
	}

	/**
	 * The default of a domain without 0: its smallest value within the type, from the
	 * bounds at their own types; none when the domain holds 0 or no value of the type.
	 */
	@Test
	void theSmallestValueOfADomainWithout0() {
		List<PSSExpression> none = List.of();
		assertEquals(big(1), smallest(ranges("1", "2", "4"), none, 5, false));
		assertEquals(big(-10), smallest(ranges("-10..-5"), none, 65, true));
		assertNull(smallest(ranges("-10..5"), none, 65, true));
		assertEquals(big(10), smallest(null, from("10"), 5, false));
		assertEquals(big(-16), smallest(null, to("-5"), 5, true));
		assertEquals(big(3), smallest(ranges("7", "3"), none, 4, false));
		assertEquals(big(5), smallest(ranges("300..255", "5"), none, 8, false));
		assertEquals(big(2), smallest(null, from("4'hF + 4'h3"), 4, false));
		assertEquals(big(-8), smallest(ranges("-20..-3"), none, 4, true));
		assertEquals(big(7), smallest(ranges("7"), none, 4, true));
		assertNull(smallest(ranges("8"), none, 4, true));
		assertEquals(big(5), smallest(null, from("5"), 128, false));
		assertEquals(BigInteger.ONE.shiftLeft(127).negate(), smallest(null, to("-5"), 128, true));
		assertEquals(big(9), smallest(ranges("5..3", "9"), none, 4, false));
		assertEquals(big(15), smallest(ranges("~4'h0"), none, 4, false));
		assertEquals(big(6), smallest(ranges("2 * 3 + (1 & 1) - (1 | 0) ^ 0"), none, 8, false));
		assertNull(smallest(ranges("5..3"), none, 4, false));
		assertNull(smallest(ranges("20"), none, 4, false));
		assertNull(smallest(null, from("20"), 4, false));
		assertNull(smallest(ranges("0"), none, 4, false));
		assertNull(smallest(ranges("1..3", "0"), none, 4, false));
		assertNull(smallest(ranges("1"), none, 0, false));
	}

	/** Only bounds built of integer literals and the operators listed give a default. */
	@Test
	void aBoundOfAnotherFormGivesNoDefault() {
		List<PSSExpression> none = List.of();
		for (String text : List.of("p::M", "x8", "p::pf(1)", "10 / 2", "10 % 7", "20 >> 1",
				"1 << 3", "true", "(1 < 2)", "(bit[4]) 3")) {
			assertNull(smallest(ranges(text), none, 8, false), text);
			assertNull(smallest(ranges("1", text), none, 8, false), text);
			assertNull(smallest(null, from(text), 8, false), text);
		}
		assertNull(smallest(ranges("1"), from("p::M"), 8, false));
	}
}
