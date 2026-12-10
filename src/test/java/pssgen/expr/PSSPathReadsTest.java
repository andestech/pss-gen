package pssgen.expr;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import pssgen.inst.PSSInst;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * The closed list of PSSPathReads and its observed evaluation: an expression is closed
 * only when every node is of a kind on the list, matched by class, so an expression
 * kind the list does not know, or a subclass of one it knows, is never closed.
 */
class PSSPathReadsTest {

	private static PSSExpression lit(int v) {
		return new PSSPrimaryExpression(new PSSIntVal(v));
	}

	/** An expression kind that the list does not know. */
	private static final class Unknown extends PSSExpression {
		@Override
		public PSSVal eval(PSSInst var) {
			return new PSSIntVal(1);
		}
	}

	/** An expression whose evaluation fails, as a division by zero does. */
	private static final class Throwing extends PSSExpression {
		@Override
		public PSSVal eval(PSSInst var) {
			throw new ArithmeticException("/ by zero");
		}
	}

	@Test
	void operatorsOnLiteralsAreClosed() {
		assertTrue(PSSPathReads.closed(lit(1)));
		assertTrue(PSSPathReads.closed(new PSSEqualExpression(new PSSAddExpression(lit(1), lit(2)), lit(3))));
		assertTrue(PSSPathReads.closed(new PSSLogicalAndExpression(new PSSUnaryMinusExpression(lit(1)), lit(0))));
	}

	@Test
	void anUnknownKindIsNotClosed() {
		assertFalse(PSSPathReads.closed(null));
		assertFalse(PSSPathReads.closed(new PSSExpression()));
		assertFalse(PSSPathReads.closed(new Unknown()));
		assertFalse(PSSPathReads.closed(new PSSEqualExpression(lit(1), new Unknown())));
		assertFalse(PSSPathReads.closed(new PSSLogicalAndExpression(lit(1), new PSSUnaryMinusExpression(new Unknown()))));
		assertFalse(PSSPathReads.closed(new PSSBinaryExpression(lit(1), "+", lit(2))));
	}

	@Test
	void aSubclassOfAKnownKindIsNotClosed() {
		PSSExpression sub = new PSSPrimaryExpression(new PSSIntVal(1)) {
		};
		assertFalse(PSSPathReads.closed(sub));
		assertFalse(PSSPathReads.closed(new PSSAddExpression(lit(1), sub)));
	}

	@Test
	void aFailedEvaluationPropagatesAndEndsTheObservation() {
		List<PSSInst> seen = new ArrayList<PSSInst>();
		assertThrows(ArithmeticException.class, () -> PSSPathReads.evalObserved(new Throwing(), null, seen::add));
		PSSPathReads.seen(new PSSInst("x", "int", false));
		assertEquals(List.of(), seen);
	}

	@Test
	void anInnerObservationRestoresTheOuterOne() {
		List<PSSInst> outer = new ArrayList<PSSInst>();
		List<PSSInst> inner = new ArrayList<PSSInst>();
		PSSInst a = new PSSInst("a", "int", false);
		PSSInst b = new PSSInst("b", "int", false);
		PSSExpression nested = new PSSExpression() {
			@Override
			public PSSVal eval(PSSInst var) {
				PSSPathReads.evalObserved(new PSSExpression() {
					@Override
					public PSSVal eval(PSSInst v) {
						PSSPathReads.seen(b);
						return new PSSIntVal(0);
					}
				}, var, inner::add);
				PSSPathReads.seen(a);
				return new PSSIntVal(1);
			}
		};
		PSSPathReads.evalObserved(nested, null, outer::add);
		assertEquals(List.of(a), outer);
		assertEquals(List.of(b), inner);
	}
}
