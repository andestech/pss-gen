package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.activity.PSSActivity;
import pssgen.activity.PSSRepeatActivity;
import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStaticConstInst;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSFunctionModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSSetModel;
import pssgen.model.PSSStringModel;
import pssgen.proc.PSSForeachProcStmt;
import pssgen.proc.PSSProcStmt;
import pssgen.proc.PSSRepeatProcStmt;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * The selfType of each path form (PSS 3.1 Table 21, "as declared"), taken from the
 * declarations: no subscript, argument or call is evaluated, a reference is only looked
 * at to see whether what it refers to holds values of its type, no static constant is
 * evaluated, and no instance is created.
 */
class SelfTypeTest {

	@TempDir
	Path tmp;

	private TypedFixture f;

	@BeforeEach
	void build() throws Exception {
		f = new TypedFixture(tmp);
	}

	private static PSSExprType i(int w) {
		return PSSExprType.of(w, true);
	}

	private static PSSExprType b(int w) {
		return PSSExprType.of(w, false);
	}

	private PSSExprType type(String text) {
		return TypedFixture.expr(text).selfType(f.root);
	}

	// --- plain names

	@Test
	void aFieldHasItsDeclaredType() {
		assertEquals(b(4), type("n4"));
		assertEquals(i(3), type("i3"));
		assertEquals(b(32), type("xa"));
		assertEquals(PSSExprType.BOOL, type("b"));
	}

	/** The type is the declaration's, not that of the value the field holds. */
	@Test
	void theTypeIsNotTakenFromTheValue() {
		f.set("i3", -1);
		assertEquals(i(3), type("i3"));
		f.set("n4", 15);
		assertEquals(b(4), type("n4"));
		// a random draw stores a value of the unsized number model
		PSSIntInst i3 = (PSSIntInst) f.field("i3");
		if (i3.getDomain() == null)
			i3.assignDomain(i3.getInitDomain());
		i3.randomize_one();
		assertEquals(PSSExprType.INT65, PSSExprType.forModel(i3.toVal().getTypeModel()));
		assertEquals(i(3), type("i3"));
	}

	@Test
	void thisAndCompNameTheActionAndItsComponent() {
		assertEquals(b(4), type("this.n4"));
		assertEquals(b(8), type("comp.cfield"));
	}

	@Test
	void aStaticConstantHasItsDeclaredType() {
		assertEquals(b(4), type("p::M"));
		assertEquals(i(8), type("p::K"));
	}

	/**
	 * The initializer of a constant is not evaluated: the selfType of K is found, and the
	 * evaluation of K, whose initializer divides by zero, fails afterwards.
	 */
	@Test
	void aStaticConstantIsNotEvaluated() {
		PSSExpression k = TypedFixture.expr("p::K");
		assertEquals(i(8), k.selfType(f.root));
		assertThrows(PSSException.class, () -> k.eval(f.root));
		assertEquals(i(8), k.selfType(f.root));
	}

	/** The value of a static constant, null until it is evaluated. */
	private Object valueOf(String id) throws Exception {
		PSSInst c = PSSStaticConstInst.unevaluated(() -> f.model.findObject("p").findStaticInst(id, f.run));
		assertTrue(c instanceof PSSStaticConstInst, String.valueOf(c));
		Field value = PSSStaticConstInst.class.getDeclaredField("m_value");
		value.setAccessible(true);
		return value.get(c);
	}

	/** selfType does not create the value of M, whose initializer evaluates; eval does. */
	@Test
	void aStaticConstantGetsItsValueFromEvalOnly() throws Exception {
		assertNull(valueOf("M"));
		assertEquals(b(4), type("p::M"));
		assertNull(valueOf("M"));
		assertEquals(15, TypedFixture.expr("p::M").eval(f.root).toInt());
		assertNotNull(valueOf("M"));
	}

	/**
	 * unevaluated holds while its body runs, also after a nested call ends, and ends with
	 * its body, also when the body fails: a constant is evaluated afterwards.
	 */
	@Test
	void unevaluatedEndsWithItsBody() {
		PSSModel p = f.model.findObject("p");
		PSSInst inner = PSSStaticConstInst.unevaluated(() -> {
			PSSStaticConstInst.unevaluated(() -> null);
			return p.findStaticInst("M", f.run);
		});
		assertTrue(inner instanceof PSSStaticConstInst, String.valueOf(inner));
		assertFalse(p.findStaticInst("M", f.run) instanceof PSSStaticConstInst);
		assertThrows(IllegalStateException.class, () -> PSSStaticConstInst.unevaluated(() -> {
			throw new IllegalStateException("not a PSSException");
		}));
		assertFalse(p.findStaticInst("M", f.run) instanceof PSSStaticConstInst);
		assertThrows(PSSException.class, () -> PSSStaticConstInst.unevaluated(() -> {
			PSSMessage.Error("", "a PSSException");
			return null;
		}));
		assertEquals(15, TypedFixture.expr("p::M").eval(f.root).toInt());
		assertThrows(PSSException.class, () -> TypedFixture.expr("p::K").eval(f.root));
	}

	// --- dotted paths, references, flow objects

	@Test
	void aDottedPathTakesTheFieldOfTheDeclaredType() {
		assertEquals(b(4), type("st.f4"));
		assertEquals(i(3), type("st.arr3[1]"));
	}

	/** h is not bound: its declared type gives the field. */
	@Test
	void aReferenceGivesTheFieldOfItsDeclaredType() {
		PSSExpression e = TypedFixture.expr("h.y12");
		assertEquals(b(12), e.selfType(f.root));
	}

	@Test
	void aFlowObjectReferenceGivesTheFieldOfItsFlowObjectType() {
		assertEquals(b(10), TypedFixture.expr("din.d10").selfType(f.cons));
	}

	// --- subscripts

	@Test
	void aSubscriptGivesTheElementOrValueType() {
		assertEquals(b(8), type("l8[0]"));
		assertEquals(i(4), type("ar4[2]"));
		assertEquals(i(6), type("mp[3]"));
		assertEquals(i(7), type("fixed[1]"));
	}

	@Test
	void aBitSelectIsBit() {
		assertEquals(b(1), type("n4[2]"));
		assertEquals(b(1), type("xa[31]"));
	}

	@Test
	void aPartSelectWithLiteralBoundsHasItsSize() {
		assertEquals(b(4), type("xa[7:4]"));
		assertEquals(b(1), type("xa[3:3]"));
		assertEquals(b(32), type("xa[31:0]"));
	}

	/** A field in the msb or in the lsb, msb below lsb, a negative lsb, a bool path: NONE. */
	@Test
	void aPartSelectWithOtherBoundsIsNone() {
		assertEquals(PSSExprType.NONE, type("xa[n4:0]"));
		assertEquals(PSSExprType.NONE, type("xa[3:n4]"));
		assertEquals(PSSExprType.NONE, type("xa[2:3]"));
		assertEquals(PSSExprType.NONE, type("xa[3:-1]"));
		assertEquals(PSSExprType.NONE, type("b[1:0]"));
	}

	/**
	 * A bound that names a static constant (PSS 3.1 Section 8.2) is evaluated, also while
	 * the constant has no value in the run: the query reads it, which gives it its value.
	 * p::M is 15, so xa[p::M:0] is bit[16], xa[p::M - 8:0] is bit[8] and xa[p::M:12] is
	 * bit[4]. A constant whose value fails (p::K, whose initializer divides by zero) gives
	 * NONE and stays without a value.
	 */
	@Test
	void aPartSelectWithAConstantBound() throws Exception {
		assertNull(valueOf("M"));
		assertEquals(b(16), type("xa[p::M:0]"));
		assertNotNull(valueOf("M"));
		assertEquals(b(16), type("xa[p::M:0]"));
		assertEquals(b(8), type("xa[p::M - 8:0]"));
		assertEquals(b(4), type("xa[p::M:12]"));
		assertEquals(PSSExprType.NONE, type("xa[p::K:0]"));
		assertNull(valueOf("K"));
		assertThrows(PSSException.class, () -> TypedFixture.expr("p::K").eval(f.root));
		assertEquals(PSSExprType.NONE, type("xa[p::K:0]"));
	}

	/**
	 * A static constant with no value in the run in the lsb is read too: p::M is 15, so
	 * xa[20:p::M] is bit[6].
	 */
	@Test
	void anUnreadConstantInTheLsbIsRead() throws Exception {
		assertNull(valueOf("M"));
		assertEquals(b(6), type("xa[20:p::M]"));
		assertNotNull(valueOf("M"));
	}

	/**
	 * Inside a resolution that creates nothing and inside a lookup of declarations, a
	 * constant with no value in the run cannot take it: the part-select is NONE and the
	 * constant stays without a value.
	 */
	@Test
	void anUnreadConstantIsNotReadWhereNothingIsCreated() throws Exception {
		assertEquals(PSSExprType.NONE, PSSStaticConstInst.unevaluated(() -> type("xa[p::M:0]")));
		assertNull(valueOf("M"));
	}

	/** PSS 3.1 Section 8.6.1: an msb that is not below the size of the path is out of bounds. */
	@Test
	void aPartSelectOutOfBoundsIsNone() {
		assertEquals(b(32), type("xa[31:0]"));
		assertEquals(PSSExprType.NONE, type("xa[32:0]"));
		assertEquals(PSSExprType.NONE, type("xa[40:0]"));
		assertEquals(PSSExprType.NONE, type("xa[2147483646:0]"));
		assertEquals(PSSExprType.NONE, type("n4[4:1]"));
		assertEquals(b(3), type("n4[3:1]"));
	}

	/**
	 * A bound whose evaluation fails, or whose value is no integer (a string): NONE, and
	 * the failure does not leave selfType.
	 */
	@Test
	void aPartSelectWithAFailingBoundIsNone() {
		for (String bound : List.of("1/0", "1 >> -1", "\"s\"")) {
			assertThrows(PSSException.class, () -> PSSTyped.value(TypedFixture.expr(bound), f.root).toBigInteger(), bound);
			assertEquals(PSSExprType.NONE, type("xa[" + bound + ":0]"), bound);
			assertEquals(PSSExprType.NONE, type("xa[3:" + bound + "]"), bound);
		}
	}

	// --- calls

	/**
	 * The call pkg::id(1) as a function call node with a package qualifier; in an
	 * expression the parser reads the same text as a reference path.
	 */
	private static PSSFunctionCallExpression qualifiedCall(String pkg, String id) {
		List<PSSExpression> args = new ArrayList<PSSExpression>();
		args.add(TypedFixture.expr("1"));
		PSSFunctionCallExpression call = new PSSFunctionCallExpression(null, id, args, PSSScope.Context.EXEC_BLOCK);
		call.setPackage(pkg);
		return call;
	}

	@Test
	void aCallHasTheReturnTypeOfItsFunction() {
		assertEquals(b(16), type("cf(1)"));
		assertEquals(b(8), type("p::pf(1)"));
		assertEquals(b(8), qualifiedCall("p", "pf").selfType(f.root));
		assertEquals(b(8), qualifiedCall("::p", "pf").selfType(f.root));
	}

	@Test
	void aBuiltInMethodHasItsSignatureType() {
		assertEquals(PSSExprType.INT32, type("l8.size()"));
		assertEquals(PSSExprType.INT32, type("ar4.size()"));
		assertEquals(PSSExprType.INT32, type("mp.size()"));
		assertEquals(PSSExprType.INT32, type("s5.size()"));
		assertEquals(PSSExprType.INT32, type("ar4.sum()"));
		assertEquals(b(8), type("l8.pop_front()"));
		assertEquals(b(8), type("l8.pop_back()"));
		assertEquals(b(8), type("l8.delete(0)"));
		assertEquals(i(6), type("mp.delete(3)"));
	}

	/** A method that returns a collection, and one not on the list, is NONE. */
	@Test
	void anyOtherMethodIsNone() {
		assertEquals(PSSExprType.NONE, type("mp.keys()"));
		assertEquals(PSSExprType.NONE, type("mp.values()"));
		assertEquals(PSSExprType.NONE, type("l8.no_such()"));
		assertEquals(PSSExprType.NONE, type("ar4.pop_front()"));
	}

	/** A path after a call: the element or field of the declared return type. */
	@Test
	void aPathAfterACallTakesTheReturnType() {
		PSSScope.Context ctx = PSSScope.Context.EXEC_BLOCK;
		PSSMemberPathElemExpression call = new PSSMemberPathElemExpression("smk", new ArrayList<PSSExpression>(), null, ctx);
		new PSSMemberPathElemExpression("f4", ctx).setParent(call);
		assertEquals(b(4), new PSSRefPathExpression(null, call, null, null).selfType(f.root));
		List<PSSExpression> args = new ArrayList<PSSExpression>();
		args.add(new PSSPrimaryExpression(new PSSIntVal(1)));
		PSSMemberPathElemExpression bit = new PSSMemberPathElemExpression("cf", args,
			new PSSPrimaryExpression(new PSSIntVal(3)), ctx);
		assertEquals(b(1), new PSSRefPathExpression(null, bit, null, null).selfType(f.root));
	}

	// --- the kinds that are NONE

	@Test
	void enumsStringsAndCollectionsAreNone() {
		assertEquals(PSSExprType.NONE, type("c"));
		assertEquals(PSSExprType.NONE, type("color_e::GREEN"));
		assertEquals(PSSExprType.NONE, type("str"));
		assertEquals(PSSExprType.NONE, type("l8"));
		assertEquals(PSSExprType.NONE, type("st"));
		assertEquals(PSSExprType.NONE, type("h"));
		assertEquals(PSSExprType.NONE, type("no_such_field"));
		assertEquals(PSSExprType.NONE, type("st.no_such_field"));
	}

	/**
	 * The int rule matches the exact class PSSIntInst and a subclass that overrides
	 * hasDeclaredType (the index of a procedural repeat, see the sample
	 * test_repeat_index_type): an enum, and any other subclass, are not on the list;
	 * neither is an instance that holds values as given, whose value need not be of its
	 * width and signedness.
	 */
	@Test
	void theIntRuleMatchesTheExactClass() {
		assertEquals(b(5), PSSExprType.forModel(PSSDeclaredTypes.of(new PSSIntInst("x", false, 5, false))));
		assertEquals(i(5), PSSExprType.forModel(PSSDeclaredTypes.of(new PSSIntInst("x", false, 5, true))));
		assertNull(PSSDeclaredTypes.of(new PSSIntInst("x", false, 5, false) {
		}));
		PSSIntInst given = new PSSIntInst("x", false, 5, false);
		given.holdValuesAsGiven();
		assertNull(PSSDeclaredTypes.of(given));
		assertNull(PSSDeclaredTypes.of(f.field("c")));
	}

	/** Each rule is a closed list whose default is null (NONE). */
	@Test
	void theRulesDefaultToNone() {
		assertNull(PSSDeclaredTypes.of(null));
		assertNull(PSSDeclaredTypes.of(new PSSInst("x", "", false)));
		assertNull(PSSDeclaredTypes.indexed(new PSSStringModel()));
		assertNull(PSSDeclaredTypes.indexed(null));
		assertEquals(1, ((PSSIntModel) PSSDeclaredTypes.indexed(new PSSIntModel(8, true))).getSize());
		PSSListModel list = new PSSListModel(new PSSIntModel(8, false));
		assertNull(PSSDeclaredTypes.builtin(list, "insert"));
		assertNull(PSSDeclaredTypes.builtin(new PSSStringModel(), "pop_front"));
		assertNull(PSSDeclaredTypes.builtin(new PSSMapModel(new PSSIntModel(4, false), new PSSIntModel(6, true)), "sum"));
		assertNotNull(PSSDeclaredTypes.builtin(new PSSArrayModel(new PSSIntModel(4, true),
			new PSSPrimaryExpression(new PSSIntVal(3))), "sum"));
		assertNull(PSSDeclaredTypes.builtin(new PSSArrayModel(new PSSStringModel(), new PSSPrimaryExpression(new PSSIntVal(3))),
			"sum"));
		assertNull(PSSDeclaredTypes.returnType(null));
		assertNull(PSSDeclaredTypes.returnType(list));
	}

	// --- the scopes a statement makes

	/** A parameter and a local of a function invocation have their declared types. */
	@Test
	void aParameterAndALocalHaveTheirDeclaredTypes() {
		PSSFunctionModel loc = (PSSFunctionModel) f.top.getTypeModel().findDeclaration("loc");
		PSSFunctionInst call = loc.declInst(f.top, new ArrayList<PSSVal>(List.of(new PSSIntVal(3))));
		PSSScope.Context ctx = PSSScope.Context.FUNCTION_BODY;
		assertEquals(b(5), TypedFixture.expr("q", ctx).selfType(call));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("w", ctx).selfType(call));
		loc.getStatements().get(0).eval(call);
		assertEquals(i(7), TypedFixture.expr("w", ctx).selfType(call));
		assertEquals(b(7), TypedFixture.expr("q + w", ctx).selfType(call));
	}

	/**
	 * An invocation of the function id of the root component with the one actual a, its
	 * parameter a bound to the actual as eval binds it before the body runs.
	 */
	private PSSFunctionInst call(String id, PSSVal a) {
		PSSFunctionModel m = (PSSFunctionModel) f.top.getTypeModel().findDeclaration(id);
		PSSFunctionInst c = m.declInst(f.top, new ArrayList<PSSVal>(List.of(a)));
		PSSInst formal = null;
		for (PSSInst p : c.getInsts())
			if (p.getId().equals("a"))
				formal = p;
		assertTrue(formal instanceof PSSRefInst, String.valueOf(formal));
		formal.assign(a);
		assertNotNull(((PSSRefInst) formal).referenceOrNull());
		return c;
	}

	/** A handle to the instance inst, as a call passes a collection variable. */
	private static PSSVal handle(PSSInst inst) {
		return new PSSRefVal(new PSSRefModel(inst.getTypeModel()), inst);
	}

	private static PSSExprType type(String text, PSSInst scope) {
		return TypedFixture.expr(text, PSSScope.Context.FUNCTION_BODY).selfType(scope);
	}

	/**
	 * A parameter a of type list<int[8]> has its declared type where what it refers to
	 * holds values of that type: a temporary of that type, given a value, and a handle to
	 * a list<int[8]> variable. A handle to a list of another element width or signedness
	 * and a list that holds values as given have no type, a[0], a.size() and
	 * a.pop_back() and the part-select a[0][3:0] included, as has a temporary of an array
	 * type of a named size, which holds values as given.
	 */
	@Test
	void anAggregateParameterIsTypedWhereItsReferentHoldsItsType() {
		PSSFunctionInst by_value = call("r8", f.field("li8").toVal());
		assertEquals(i(8), type("a[0]", by_value));
		assertEquals(i(32), type("a.size()", by_value));
		assertEquals(i(8), type("a.pop_back()", by_value));
		assertEquals(b(4), type("a[0][3:0]", by_value));
		PSSFunctionInst same = call("r8", handle(f.field("li8")));
		assertEquals(i(8), type("a[0]", same));
		for (String other : List.of("my_list", "l8")) {
			PSSFunctionInst call = call("r8", handle(f.field(other)));
			for (String e : List.of("a[0]", "a.size()", "a.pop_back()", "a[0] + a[1]", "a[0][3:0]"))
				assertEquals(PSSExprType.NONE, type(e, call), other + ": " + e);
		}
		PSSListInst given = PSSListInst.ofElementDataType("", new PSSIntModel(8, true));
		PSSListInst kept = PSSListInst.ofElementDataType("", new PSSIntModel(8, true));
		given.holdValuesAsGiven();
		assertTrue(given.holdsValuesAsGiven());
		assertFalse(kept.holdsValuesAsGiven());
		assertEquals(PSSExprType.NONE, type("a[0]", call("r8", handle(given))));
		assertEquals(i(8), type("a[0]", call("r8", handle(kept))));
		PSSFunctionInst named = call("rn", f.field("ar4").toVal());
		assertEquals(PSSExprType.NONE, type("a[0]", named));
	}

	/** A reference that refers to nothing yet has the type it is declared with. */
	@Test
	void anUnboundAggregateReferenceHasItsDeclaredType() {
		PSSListModel l = new PSSListModel(new PSSIntModel(8, true));
		PSSRefInst r = new PSSRefInst("r", new PSSRefModel(l));
		assertNull(r.referenceOrNull());
		assertSame(l, PSSDeclaredTypes.of(r));
	}

	/**
	 * A call whose return type is a collection type that holds an integer has no type, nor
	 * has a path from it, size() included; a call of a scalar or struct type keeps its
	 * return type, and so does a path from a call of a list<string>: its size() is int.
	 */
	@Test
	void aCallOfAnIntegerCollectionTypeHasNoType() {
		for (String e : List.of("mk()", "mk()[0]", "mk().size()", "mk().pop_back()"))
			assertEquals(PSSExprType.NONE, type(e), e);
		assertEquals(b(16), type("cf(1)"));
		assertEquals(b(4), type("smk().f4"));
		assertEquals(i(32), type("ms().size()"));
	}

	@Test
	void sameIntegersComparesWidthAndSignednessAtEachDepth() {
		PSSModel i8 = new PSSIntModel(8, true);
		PSSModel b8 = new PSSIntModel(8, false);
		PSSModel arr = new PSSArrayModel(i8, new PSSPrimaryExpression(new PSSIntVal(3)));
		PSSModel arr5 = new PSSArrayModel(i8, new PSSPrimaryExpression(new PSSIntVal(5)));
		assertTrue(PSSDeclaredTypes.sameIntegers(new PSSListModel(i8), arr));
		assertTrue(PSSDeclaredTypes.sameIntegers(arr, arr5));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSListModel(i8), new PSSListModel(b8)));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSListModel(i8), new PSSSetModel(i8)));
		assertTrue(PSSDeclaredTypes.sameIntegers(new PSSSetModel(i8), new PSSSetModel(i8)));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSSetModel(i8), new PSSSetModel(b8)));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSMapModel(i8, i8),
				new PSSMapModel(i8, b8)));
		assertTrue(PSSDeclaredTypes.sameIntegers(new PSSMapModel(new PSSStringModel(), i8),
				new PSSMapModel(new PSSStringModel(), i8)));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSMapModel(b8, i8),
				new PSSMapModel(i8, i8)));
		assertFalse(PSSDeclaredTypes.sameIntegers(new PSSListModel(new PSSListModel(i8)),
				new PSSListModel(new PSSListModel(new PSSIntModel(9, true)))));
		assertFalse(PSSDeclaredTypes.sameIntegers(i8, new PSSStringModel()));
		assertTrue(PSSDeclaredTypes.holdsInteger(new PSSMapModel(new PSSStringModel(), i8)));
		assertFalse(PSSDeclaredTypes.holdsInteger(new PSSListModel(new PSSStringModel())));
	}

	/**
	 * A procedural statement that records the selfType and the value of names in the
	 * scope it runs in; the value shows that the name is found.
	 */
	private static final class Probe extends PSSProcStmt {
		final List<PSSExprType> types = new ArrayList<PSSExprType>();
		final List<Integer> values = new ArrayList<Integer>();
		private final List<String> m_names;

		Probe(String... names) {
			m_names = List.of(names);
		}

		@Override
		public void eval(PSSInst inst) {
			for (String name : m_names) {
				types.add(TypedFixture.expr(name).selfType(inst));
				values.add(TypedFixture.expr(name).eval(inst).toInt());
			}
		}
	}

	/**
	 * PSS 3.1 Section 20.7.6 b) gives the index of a procedural repeat no type; PSSGen
	 * gives it int. The iterator of a foreach over l8, a list<bit[8]>, has the element
	 * type bit[8] (20.7.8 c)), and its index is int (20.7.8 d) 1)).
	 */
	@Test
	void theIndexOfAProceduralLoopIsTyped() {
		Probe repeat = new Probe("i");
		new PSSRepeatProcStmt("i", new PSSPrimaryExpression(new PSSIntVal(1)), repeat).eval(f.root);
		assertEquals(List.of(i(32)), repeat.types);
		assertEquals(List.of(0), repeat.values);
		((PSSListInst) f.field("l8")).pushBack(new PSSIntVal(7));
		Probe foreach = new Probe("it", "ix");
		new PSSForeachProcStmt("it", TypedFixture.expr("l8"), "ix", foreach).eval(f.root);
		assertEquals(List.of(b(8), i(32)), foreach.types);
		assertEquals(List.of(7, 0), foreach.values);
	}

	/** The index of an activity repeat is an int field (exact class PSSIntInst): int. */
	@Test
	void theIndexOfAnActivityRepeatIsInt() {
		List<PSSExprType> types = new ArrayList<PSSExprType>();
		List<Integer> values = new ArrayList<Integer>();
		PSSActivity body = new PSSActivity() {
			@Override
			public void evalActivity(PSSInst inst) {
				types.add(TypedFixture.expr("i", PSSScope.Context.ACTIVITY).selfType(inst));
				values.add(TypedFixture.expr("i", PSSScope.Context.ACTIVITY).eval(inst).toInt());
			}

			@Override
			public void dump(String indent) {
			}
		};
		new PSSRepeatActivity(new PSSPrimaryExpression(new PSSIntVal(2)), body, "i").evalActivity(f.root);
		assertEquals(List.of(PSSExprType.INT32, PSSExprType.INT32), types);
		assertEquals(List.of(0, 1), values);
	}

	// --- no scope

	/**
	 * A lookup that fails gives NONE, and the failure does not leave selfType: a package
	 * that is not found for a call, this or comp outside an action, a qualifier whose
	 * lookup raises an error.
	 */
	@Test
	void aFailingLookupIsNone() {
		assertThrows(PSSException.class, () -> TypedFixture.expr("q::f(1)").eval(f.root));
		assertEquals(PSSExprType.NONE, type("q::f(1)"));
		assertThrows(PSSException.class, () -> qualifiedCall("q", "f").eval(f.root));
		assertEquals(PSSExprType.NONE, qualifiedCall("q", "f").selfType(f.root));
		assertEquals(PSSExprType.NONE, type("q::K"));
		assertThrows(PSSException.class, () -> TypedFixture.expr("this.n4").eval(f.top));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("this.n4").selfType(f.top));
		assertThrows(PSSException.class, () -> TypedFixture.expr("comp.cfield").eval(f.top));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("comp.cfield").selfType(f.top));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("comp").selfType(f.top));
		PSSModel failing = new PSSModel("failing") {
			@Override
			public PSSModel findDeclaration(String id) {
				PSSMessage.Error("", "no lookup");
				return null;
			}
		};
		PSSInst scope = new PSSInst("x", "", failing, false);
		assertEquals(PSSExprType.NONE, TypedFixture.expr("q::K").selfType(scope));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("q::f(1)").selfType(scope));
		assertEquals(PSSExprType.NONE, qualifiedCall("q", "f").selfType(scope));
	}

	/** A named type whose resolution raises an error is no type. */
	@Test
	void aTypeNameThatFailsToResolveIsNone() {
		PSSDataTypeModel failing = new PSSDataTypeModel(new PSSModel(""), "t") {
			@Override
			public PSSModel resolve() {
				PSSMessage.Error("", "no type");
				return null;
			}
		};
		assertThrows(PSSException.class, failing::resolve);
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(failing));
		assertEquals(PSSExprType.NONE, new PSSCastExpression(failing, TypedFixture.expr("n4"), "", "").selfType(f.root));
		assertNull(PSSTyped.resolved(failing));
		assertNull(PSSDeclaredTypes.declared(failing));
		assertNull(PSSTyped.elementType(failing));
		assertEquals(0, PSSTyped.assign(TypedFixture.expr("4'hF + 4'h1"), f.root, failing).toInt());
	}

	/** No scope: no lookup is done and nothing is dereferenced. */
	@Test
	void aNullScopeIsNone() {
		for (String text : List.of("n4", "p::M", "st.f4", "cf(1)", "p::pf(1)", "l8.size()", "xa[7:4]", "n4[2]"))
			assertEquals(PSSExprType.NONE, TypedFixture.expr(text).selfType(null), text);
		assertNull(TypedFixture.expr("n4").declaredType(null));
		assertNull(TypedFixture.expr("cf(1)").declaredType(null));
		assertNull(new PSSMemberPathElemExpression("n4", PSSScope.Context.EXEC_BLOCK).declaredType(null, null));
		assertEquals(PSSExprType.NONE, new PSSMemberPathElemExpression("n4", PSSScope.Context.EXEC_BLOCK).selfType(null));
	}

	/** The type of an element after the first is not its own: only the whole path has one. */
	@Test
	void anElementAfterTheFirstIsNone() {
		PSSScope.Context ctx = PSSScope.Context.EXEC_BLOCK;
		PSSMemberPathElemExpression st = new PSSMemberPathElemExpression("st", ctx);
		PSSMemberPathElemExpression f4 = new PSSMemberPathElemExpression("f4", ctx);
		f4.setParent(st);
		assertEquals(PSSExprType.NONE, f4.selfType(f.root));
		assertEquals(b(4), st.selfType(f.root));
	}

	// --- no side effect

	/** An expression that counts each use of it. */
	private static final class Counting extends PSSExpression {
		int uses;

		@Override
		public PSSExprType selfType(PSSInst scope) {
			uses++;
			return PSSExprType.INT65;
		}

		@Override
		public PSSVal eval(PSSInst var) {
			uses++;
			return new PSSIntVal(0);
		}

		@Override
		public PSSVal evalAt(PSSInst scope, PSSExprType p) {
			uses++;
			return new PSSIntVal(0);
		}

		@Override
		public ArrayList<PSSInst> getInsts(PSSInst var) {
			uses++;
			return new ArrayList<PSSInst>();
		}
	}

	/** A subscript and an argument are not used at all by selfType. */
	@Test
	void aSubscriptOrAnArgumentIsNotEvaluated() {
		PSSScope.Context ctx = PSSScope.Context.EXEC_BLOCK;
		Counting index = new Counting();
		PSSMemberPathElemExpression l8 = new PSSMemberPathElemExpression("l8", null, index, ctx);
		assertEquals(b(8), new PSSRefPathExpression(null, l8, null, null).selfType(f.root));
		PSSMemberPathElemExpression st = new PSSMemberPathElemExpression("st", ctx);
		PSSMemberPathElemExpression arr = new PSSMemberPathElemExpression("arr3", null, index, ctx);
		arr.setParent(st);
		assertEquals(i(3), new PSSRefPathExpression(null, st, null, null).selfType(f.root));
		Counting arg = new Counting();
		List<PSSExpression> args = new ArrayList<PSSExpression>();
		args.add(arg);
		PSSMemberPathElemExpression call = new PSSMemberPathElemExpression("cf", args, index, ctx);
		assertEquals(b(1), new PSSRefPathExpression(null, call, null, null).selfType(f.root));
		assertEquals(b(16), new PSSFunctionCallExpression(null, "cf", args, ctx).selfType(f.root));
		PSSMemberPathElemExpression del = new PSSMemberPathElemExpression("l8", ctx);
		new PSSMemberPathElemExpression("delete", args, null, ctx).setParent(del);
		assertEquals(b(8), new PSSRefPathExpression(null, del, null, null).selfType(f.root));
		assertEquals(0, index.uses);
		assertEquals(0, arg.uses);
	}

	/** pop_front is not called: the list keeps its elements. */
	@Test
	void aMethodIsNotCalled() {
		PSSListInst l8 = (PSSListInst) f.field("l8");
		l8.pushBack(new PSSIntVal(7));
		assertEquals(b(8), type("l8.pop_front()"));
		assertEquals(b(8), type("l8.delete(0)"));
		assertEquals(1, l8.elements().size());
		assertEquals(7, l8.elements().get(0).toVal().toInt());
	}

	/** No form creates an instance, and none binds the reference h. */
	@Test
	void noInstanceIsCreatedOrBound() {
		int before = TypedFixture.count(f.top);
		for (String text : List.of("n4", "this.n4", "comp.cfield", "p::M", "p::K", "st.f4", "st.arr3[1]", "h.y12", "l8[0]",
				"ar4[2]", "mp[3]", "fixed[1]", "n4[2]", "xa[7:4]", "cf(1)", "p::pf(1)", "l8.size()", "l8.pop_front()",
				"mp.delete(3)", "c", "color_e::GREEN", "str", "no_such_field"))
			type(text);
		assertEquals(before, TypedFixture.count(f.top));
		assertThrows(PSSException.class, () -> TypedFixture.expr("h.y12").eval(f.root));
	}
}
