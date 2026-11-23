package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Field;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import pssgen.inst.PSSInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSStaticConstInst;
import pssgen.model.PSSDataInstModel;
import pssgen.util.PSSException;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The type of a part-select as the target of an assignment (PSS 3.1 Table 23,
 * PSSRefPathExpression.partSelectTargetType): bit[msb-lsb+1] from the values of bounds
 * built of literals, operators and paths without a part-select, an index or a call,
 * which are evaluated for it as the store evaluates them and cut to an int as the store
 * cuts them; an error in such a bound leaves the query. NONE, with no bound evaluated,
 * for a bound with an index or a call and for a path of another type; NONE for a null
 * scope and for a part that is no valid part of the path.
 */
class PartSelectTargetTest {

	@TempDir
	Path tmp;

	private TypedFixture f;

	@BeforeEach
	void build() throws Exception {
		f = new TypedFixture(tmp);
	}

	private static PSSExprType b(int w) {
		return PSSExprType.of(w, false);
	}

	private static PSSRefPathExpression path(String text) {
		return (PSSRefPathExpression) TypedFixture.expr(text);
	}

	private PSSExprType target(String text) {
		return path(text).partSelectTargetType(f.root);
	}

	private PSSStaticConstInst constant(String id) {
		return (PSSStaticConstInst) PSSStaticConstInst.unevaluated(
				() -> f.model.findObject("p").findStaticInst(id, f.run));
	}

	private Object valueOf(String id) throws Exception {
		Field value = PSSStaticConstInst.class.getDeclaredField("m_value");
		value.setAccessible(true);
		return value.get(constant(id));
	}

	/** The message of the error that body stops with. */
	private static String error(Runnable body) {
		return assertThrows(PSSException.class, body::run).getMessage();
	}

	/** A field in a bound is read: n4 = 6 gives xa[n4:0] the type bit[7], n4 + 1 bit[8]. */
	@Test
	void aFieldBoundIsEvaluated() {
		f.set("n4", 6);
		assertEquals(b(7), target("xa[n4:0]"));
		assertEquals(b(8), target("xa[n4 + 1:0]"));
		assertEquals(b(3), target("xa[n4:n4 - 2]"));
	}

	/**
	 * A static constant that has no value yet is read, which initializes it: xa[p::M:0] is
	 * bit[16] where the type query of the expression gives NONE before the read. Once it
	 * is read, the same target is bit[16] again.
	 */
	@Test
	void aConstantBoundIsEvaluatedWhetherOrNotItWasRead() throws Exception {
		assertNull(valueOf("M"));
		assertEquals(PSSExprType.NONE, TypedFixture.expr("xa[p::M:0]").selfType(f.root));
		assertEquals(b(16), target("xa[p::M:0]"));
		assertNotNull(valueOf("M"));
		assertEquals(b(16), target("xa[p::M:0]"));
	}

	/**
	 * A bound with an index or a call is not evaluated: my_list holds 1, so evaluating
	 * xa[my_list[0]:0] would give bit[2] and xa[3:my_list[0]] bit[3], and the argument
	 * 1 / 0 of p::pf would stop.
	 */
	@Test
	void aBoundWithAnIndexOrACallIsNone() {
		((PSSListInst) f.field("my_list")).pushBack(new PSSIntVal(BigInteger.ONE));
		assertEquals(b(2), target("xa[1:0]"));
		assertEquals(PSSExprType.NONE, target("xa[my_list[0]:0]"));
		assertEquals(PSSExprType.NONE, target("xa[3:my_list[0]]"));
		assertEquals(PSSExprType.NONE, target("xa[p::pf(1 / 0):0]"));
		assertEquals(PSSExprType.NONE, target("xa[3:p::pf(1 / 0)]"));
	}

	/**
	 * A bound is cut to an int, its low 32 bits, as the store cuts it: as a target
	 * xa[0x1_0000_0003:0] is bit[4], and so is xa[3:0x1_0000_0000], whose lsb is cut to 0,
	 * where the type query of the same part-selects, which takes the bounds whole, gives
	 * NONE (an msb not below 32, an msb below the lsb); the store writes the 4 bits of 255
	 * to xa[3:0] for the msb 0x1_0000_0003 and the lsb 0x1_0000_0000.
	 */
	@Test
	void aBoundAboveTheIntRangeIsCut() {
		assertEquals(b(4), target("xa[0x1_0000_0003:0]"));
		assertEquals(PSSExprType.NONE,
				TypedFixture.expr("xa[0x1_0000_0003:0]").selfType(f.root));
		assertEquals(b(4), target("xa[3:0x1_0000_0000]"));
		assertEquals(PSSExprType.NONE,
				TypedFixture.expr("xa[3:0x1_0000_0000]").selfType(f.root));
		f.set("xa", 0);
		path("xa[0x1_0000_0003:0x1_0000_0000]").assign(f.root,
				new PSSIntVal(BigInteger.valueOf(255)));
		assertEquals(15, f.field("xa").toVal().toInt());
	}

	/**
	 * A bound whose evaluation stops stops the query, with the message the store gives for
	 * the same bound: a division by zero, a static constant whose initializer divides by
	 * zero, a bool field and a string.
	 */
	@Test
	void aFailingBoundStopsTheQueryAsTheStore() {
		for (String bound : List.of("1/0", "p::K", "b", "\"s\"")) {
			for (String text : List.of("xa[" + bound + ":0]", "xa[3:" + bound + "]")) {
				PSSRefPathExpression t = path(text);
				String query = error(() -> t.partSelectTargetType(f.root));
				String store = error(() -> t.assign(f.root, new PSSIntVal(BigInteger.ONE)));
				assertEquals(store, query, text);
			}
		}
	}

	/**
	 * The msb is evaluated first, as the store evaluates it: where both bounds fail, the
	 * message is the msb's.
	 */
	@Test
	void theMsbIsEvaluatedFirst() {
		PSSRefPathExpression t = path("xa[1/0:\"s\"]");
		String query = error(() -> t.partSelectTargetType(f.root));
		assertEquals(error(() -> target("xa[1/0:0]")), query);
		assertNotEquals(error(() -> target("xa[3:\"s\"]")), query);
		assertEquals(error(() -> t.assign(f.root, new PSSIntVal(BigInteger.ONE))), query);
	}

	/**
	 * The assignment stops at a failing bound before its source is evaluated: the source
	 * l8[0] would stop on the empty list l8.
	 */
	@Test
	void aFailingBoundStopsBeforeTheSource() {
		String bound = error(() -> target("xa[1/0:0]"));
		String source = error(() -> TypedFixture.expr("l8[0]").eval(f.root));
		assertNotEquals(bound, source);
		assertEquals(bound, error(() -> PSSTyped.assignPath(TypedFixture.expr("l8[0]"), f.root,
				path("xa[1/0:0]"))));
	}

	/**
	 * The initializer of a static constant that fails runs once when an assignment whose
	 * target bound names the constant is executed: the type step stops, so the store, which
	 * would read the constant again, is not reached.
	 */
	@Test
	void aFailingConstantInitializerRunsOnce() throws Exception {
		PSSStaticConstInst k = constant("K");
		Field decl_field = PSSStaticConstInst.class.getDeclaredField("m_decl");
		decl_field.setAccessible(true);
		PSSDataInstModel decl = (PSSDataInstModel) decl_field.get(k);
		Field init_field = PSSDataInstModel.class.getDeclaredField("m_init_exp");
		init_field.setAccessible(true);
		PSSExpression init = (PSSExpression) init_field.get(decl);
		int[] runs = { 0 };
		init_field.set(decl, new PSSExpression() {
			@Override
			public PSSVal eval(PSSInst var) {
				runs[0]++;
				return init.eval(var);
			}
		});
		PSSRefPathExpression t = path("xa[p::K:0]");
		error(() -> {
			PSSVal v = PSSTyped.assignPath(TypedFixture.expr("1"), f.root, t);
			t.assign(f.root, v);
		});
		assertEquals(1, runs[0]);
	}

	/** msb below lsb, a negative lsb, an msb not below the size of the path: NONE. */
	@Test
	void anInvalidPartIsNone() {
		assertEquals(b(32), target("xa[31:0]"));
		assertEquals(PSSExprType.NONE, target("xa[32:0]"));
		assertEquals(PSSExprType.NONE, target("xa[2:3]"));
		assertEquals(PSSExprType.NONE, target("xa[3:-1]"));
	}

	/** A path of another type is NONE with no bound evaluated: the bound 1/0 would stop. */
	@Test
	void aPathOfAnotherTypeEvaluatesNoBound() {
		assertEquals(PSSExprType.NONE, target("b[1/0:0]"));
	}

	/**
	 * A bound is evaluated as a self-determined expression, as the store evaluates it:
	 * 4'hF + 4'h1 is 0 at bit[4], so xa[4'hF + 4'h1:0] is bit[1] and xa[20:4'hF + 4'h1]
	 * bit[21]; on integers of unlimited size, 16 would give bit[17] and bit[5].
	 */
	@Test
	void aBoundIsSelfDetermined() {
		assertEquals(b(1), target("xa[4'hF + 4'h1:0]"));
		assertEquals(b(21), target("xa[20:4'hF + 4'h1]"));
	}

	/** In a null scope the type is NONE, and the bound 1 / 0 does not stop the query. */
	@Test
	void aNullScopeIsNone() {
		assertEquals(PSSExprType.NONE, path("xa[1 / 0:0]").partSelectTargetType(null));
	}
}
