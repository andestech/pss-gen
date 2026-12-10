package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;

import org.junit.jupiter.api.Test;

import pssgen.model.PSSBoolModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSFloatTypeModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSStringModel;

/**
 * The types of PSS 3.1 Section 8.7 (Tables 21, 22) and the 8.7.2 source type: an
 * integer type of a size and a signedness, bool, or NONE for every other kind.
 */
class PSSExprTypeTest {

	private static PSSExprType i(int w) {
		return PSSExprType.of(w, true);
	}

	private static PSSExprType b(int w) {
		return PSSExprType.of(w, false);
	}

	@Test
	void anIntegerTypeHasASizeAndASignedness() {
		PSSExprType t = i(4);
		assertEquals(4, t.width());
		assertTrue(t.isSigned());
		assertTrue(t.isInt());
		assertFalse(t.isBool());
		assertEquals(PSSExprType.Kind.INT, t.kind());
		assertEquals("int[4]", t.toString());
		assertEquals("bit[12]", b(12).toString());
		assertEquals(8, b(8).model().getSize());
		assertFalse(b(8).model().isSigned());
		assertThrows(IllegalArgumentException.class, () -> PSSExprType.of(0, false));
	}

	@Test
	void theConstantsAreTheirTypes() {
		assertEquals(i(32), PSSExprType.INT32);
		assertEquals(i(65), PSSExprType.INT65);
		assertEquals(b(65), PSSExprType.BIT65);
		assertEquals(b(1), PSSExprType.BIT1);
		assertEquals("bool", PSSExprType.BOOL.toString());
		assertEquals("none", PSSExprType.NONE.toString());
		assertNull(PSSExprType.BOOL.model());
		assertNull(PSSExprType.NONE.model());
	}

	/** The kinds are a closed list whose default, for any other operand, is NONE. */
	@Test
	void theKindsAreAClosedList() {
		assertEquals(List.of(PSSExprType.Kind.INT, PSSExprType.Kind.FLOAT, PSSExprType.Kind.BOOL, PSSExprType.Kind.NONE),
			List.of(PSSExprType.Kind.values()));
		assertEquals(PSSExprType.Kind.NONE, PSSExprType.NONE.kind());
		assertEquals(PSSExprType.Kind.BOOL, PSSExprType.BOOL.kind());
	}

	@Test
	void equalityIsByKindSizeAndSignedness() {
		assertEquals(i(4), i(4));
		assertEquals(i(4).hashCode(), i(4).hashCode());
		assertNotEquals(i(4), b(4));
		assertNotEquals(i(4), i(5));
		assertNotEquals(PSSExprType.NONE, PSSExprType.BOOL);
		assertNotEquals(PSSExprType.BOOL, b(1));
		assertNotEquals(PSSExprType.NONE, b(1));
	}

	/** Table 22: the larger size, signed only when both operands are. */
	@Test
	void largerTakesTheMaximumSizeSignedOnlyWhenBothAre() {
		assertEquals(b(8), PSSExprType.larger(i(4), b(8)));
		assertEquals(b(8), PSSExprType.larger(b(8), i(4)));
		assertEquals(i(8), PSSExprType.larger(i(8), i(4)));
		assertEquals(b(12), PSSExprType.larger(b(8), b(12)));
		assertEquals(b(65), PSSExprType.larger(i(65), b(32)));
	}

	@Test
	void largerOfANonIntegerOperandIsNone() {
		assertEquals(PSSExprType.NONE, PSSExprType.larger(i(4), PSSExprType.BOOL));
		assertEquals(PSSExprType.NONE, PSSExprType.larger(PSSExprType.NONE, i(4)));
		assertEquals(PSSExprType.NONE, PSSExprType.larger(i(4), PSSExprType.NONE));
	}

	@Test
	void commonTakesTheMaximumSizeSignedOnlyWhenAllAre() {
		assertEquals(i(4), PSSExprType.common(List.of(i(3), i(4), i(3))));
		assertEquals(b(4), PSSExprType.common(List.of(i(3), i(4), b(2))));
		assertEquals(b(12), PSSExprType.common(List.of(b(12))));
		assertEquals(PSSExprType.NONE, PSSExprType.common(List.of()));
		assertEquals(PSSExprType.NONE, PSSExprType.common(List.of(i(3), PSSExprType.BOOL)));
		assertEquals(PSSExprType.NONE, PSSExprType.common(List.of(PSSExprType.NONE, i(3))));
	}

	@Test
	void forModelGivesIntegerTypesAndBool() {
		assertEquals(b(12), PSSExprType.forModel(new PSSIntModel(12, false)));
		assertEquals(i(3), PSSExprType.forModel(new PSSIntModel(3, true)));
		assertEquals(PSSExprType.BOOL, PSSExprType.forModel(PSSBoolModel.getInstance()));
	}

	/** Every other model, and an integer model of no bits, is NONE. */
	@Test
	void forModelOfAnyOtherModelIsNone() {
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(null));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSIntModel(0, false)));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSEnumModel("e")));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSStringModel()));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSListModel(new PSSIntModel(8, false))));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSModel("other") {
		}));
	}

	/** A floating-point type is not resolved; a name that does not resolve is NONE. */
	@Test
	void forModelOfAFloatOrAnUnresolvedNameIsNone() {
		PSSModel scope = new PSSModel("");
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSFloatTypeModel(scope, "float32", "float32")));
		assertEquals(PSSExprType.NONE, PSSExprType.forModel(new PSSDataTypeModel(scope, "no_such_t")));
	}

	/** PSS 3.1 Section 8.7.2: a wider target gives its size; the signedness stays the source's. */
	@Test
	void assignToWidensToAWiderTargetKeepingTheSignedness() {
		assertEquals(b(16), b(8).assignTo(i(16)));
		assertEquals(i(16), i(8).assignTo(b(16)));
		assertEquals(i(16), i(16).assignTo(b(8)));
		assertEquals(b(8), b(8).assignTo(b(8)));
	}

	@Test
	void assignToOfANonIntegerPairKeepsTheSource() {
		assertEquals(i(4), i(4).assignTo(PSSExprType.BOOL));
		assertEquals(i(4), i(4).assignTo(PSSExprType.NONE));
		assertEquals(PSSExprType.BOOL, PSSExprType.BOOL.assignTo(i(8)));
		assertEquals(PSSExprType.NONE, PSSExprType.NONE.assignTo(i(8)));
	}

	/** Table 22 rows of the operators PSSGen rejects. */
	@Test
	void theRowsOfConditionalPowerAndReduction() {
		assertEquals(b(8), PSSExprType.conditional(i(4), b(8)));
		assertEquals(PSSExprType.NONE, PSSExprType.conditional(i(4), PSSExprType.BOOL));
		assertEquals(i(4), PSSExprType.power(i(4), b(32)));
		assertEquals(PSSExprType.NONE, PSSExprType.power(i(4), PSSExprType.NONE));
		assertEquals(PSSExprType.NONE, PSSExprType.power(PSSExprType.BOOL, i(4)));
		assertEquals(b(1), PSSExprType.reduction(i(32)));
		assertEquals(PSSExprType.NONE, PSSExprType.reduction(PSSExprType.BOOL));
	}
}
