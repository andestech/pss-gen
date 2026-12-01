package pssgen.expr;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * An integer expression as sum(coef * x) + constant over the variables a solver
 * draws (int, bit and bool fields; a bool counts as 0 or 1). Expressions evaluate
 * on BigIntegers without wrapping, so bounds derived from this form hold for eval(). A
 * domain bound node (PSSDomainBoundExpression) gives its own form, which holds for its
 * eval() too (see of).
 */
public final class PSSLinear {

	/** the random variables, in the order they first appear, with their coefficients */
	private final LinkedHashMap<PSSInst, BigInteger> m_terms;

	private final BigInteger m_constant;

	private PSSLinear(LinkedHashMap<PSSInst, BigInteger> terms, BigInteger constant) {
		m_terms = terms;
		m_constant = constant;
	}

	/** The form of the constant c. */
	static PSSLinear constant(BigInteger c) {
		return new PSSLinear(new LinkedHashMap<PSSInst, BigInteger>(), c);
	}

	public Map<PSSInst, BigInteger> terms() {
		return m_terms;
	}

	public BigInteger constant() {
		return m_constant;
	}

	/** this + k * other */
	private PSSLinear plus(PSSLinear other, BigInteger k) {
		LinkedHashMap<PSSInst, BigInteger> t = new LinkedHashMap<PSSInst, BigInteger>(m_terms);
		for (Map.Entry<PSSInst, BigInteger> e : other.m_terms.entrySet()) {
			BigInteger c = t.getOrDefault(e.getKey(), BigInteger.ZERO).add(e.getValue().multiply(k));
			if (c.signum() == 0) {
				t.remove(e.getKey());
			} else {
				t.put(e.getKey(), c);
			}
		}
		return new PSSLinear(t, m_constant.add(other.m_constant.multiply(k)));
	}

	private PSSLinear times(BigInteger k) {
		return constant(BigInteger.ZERO).plus(this, k);
	}

	/** left - right */
	public static PSSLinear difference(PSSLinear left, PSSLinear right) {
		return left.plus(right, BigInteger.ONE.negate());
	}

	/** A leaf as the form of an expression without a domain bound node takes it: its value. */
	static final BiFunction<PSSExpression, PSSVal, BigInteger> VALUE =
			(leaf, v) -> v.toBigInteger();

	/**
	 * Returns e in linear form, or null when e is not built from integer and Boolean
	 * literals, paths and calls to scalar int, bit and bool instances, unary minus, +, -
	 * and * by a constant. An instance that is not a variable (a field, a static constant,
	 * the instance a call gives) counts with its current value. A domain bound node
	 * (PSSDomainBoundExpression) as e gives the form of PSSDomainBoundExpression.linear; a
	 * domain bound node inside another expression e makes the form null.
	 *
	 * @param e          an expression
	 * @param scope      the instance e is evaluated in
	 * @param isVariable the fields the solver draws
	 * @return the linear form of e, or null
	 */
	public static PSSLinear of(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable) {
		if (e.getClass() == PSSDomainBoundExpression.class)
			return ((PSSDomainBoundExpression) e).linear(scope, isVariable);
		return of(e, scope, isVariable, VALUE);
	}

	/**
	 * Returns e in linear form as of(e, scope, isVariable) does for an expression without
	 * a domain bound node, where each literal, and each instance that is not a variable (a
	 * field, a static constant, the instance a call gives), counts with the value that
	 * operand gives for the leaf and its value; null when operand gives null. A domain
	 * bound node in e makes the form null.
	 *
	 * @param e          an expression
	 * @param scope      the instance e is evaluated in
	 * @param isVariable the fields the solver draws
	 * @param operand    the value of a leaf: of the leaf and its value
	 * @return the linear form of e, or null
	 */
	static PSSLinear of(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable,
			BiFunction<PSSExpression, PSSVal, BigInteger> operand) {
		if (e instanceof PSSPrimaryExpression) {
			// eval, not the value of the literal: a number that a comparison has placed
			// (PSSSignedNumberExpression) has its value by that comparison
			return ofValue(e, e.eval(scope), operand);
		}
		if (e.getClass() == PSSComparedOperationExpression.class) {
			// the form of the operator where eval is its result; under an unsigned comparison
			// eval takes the result modulo 2^N, which only a constant keeps in this form
			PSSComparedOperationExpression c = (PSSComparedOperationExpression) e;
			PSSLinear x = of(c.m_operation, scope, isVariable, operand);
			if (x == null || !c.unsigned(scope))
				return x;
			return x.m_terms.isEmpty() ? ofValue(e, e.eval(scope), operand) : null;
		}
		if (e instanceof PSSAddExpression) {
			PSSAddExpression a = (PSSAddExpression) e;
			return combine(of(a.m_left, scope, isVariable, operand),
					of(a.m_right, scope, isVariable, operand), BigInteger.ONE);
		}
		if (e instanceof PSSSubExpression) {
			PSSSubExpression s = (PSSSubExpression) e;
			return combine(of(s.m_left, scope, isVariable, operand),
					of(s.m_right, scope, isVariable, operand), BigInteger.ONE.negate());
		}
		if (e instanceof PSSUnaryMinusExpression) {
			PSSLinear x = of(((PSSUnaryMinusExpression) e).m_exp, scope, isVariable, operand);
			return x == null ? null : x.times(BigInteger.ONE.negate());
		}
		if (e instanceof PSSMulExpression) {
			PSSMulExpression m = (PSSMulExpression) e;
			PSSLinear l = of(m.m_left, scope, isVariable, operand);
			PSSLinear r = of(m.m_right, scope, isVariable, operand);
			if (l == null || r == null) {
				return null;
			}
			if (l.m_terms.isEmpty()) {
				return r.times(l.m_constant);
			}
			if (r.m_terms.isEmpty()) {
				return l.times(r.m_constant);
			}
			return null;
		}
		if (e.getClass() == PSSComparedPathExpression.class && ((PSSComparedPathExpression) e).readBits(scope) > 0) {
			// a drawn signed field read by its bits, v + 2^N for a negative v, has no linear
			// form; a field that is not drawn has the value eval gives it
			if (isVariable.test(e.getInst(scope)))
				return null;
			return ofValue(e, e.eval(scope), operand);
		}
		if (e instanceof PSSRefPathExpression) {
			PSSRefPathExpression r = (PSSRefPathExpression) e;
			if (r.getBitSliceFrom() != null || r.getBitSliceTo() != null) {
				return null;
			}
			return ofVariable(e, r.getInst(scope), isVariable, operand);
		}
		if (e instanceof PSSMemberPathElemExpression) {
			return ofVariable(e, e.getInst(scope), isVariable, operand);
		}
		return null;
	}

	/**
	 * The forms of e when it is a path that a comparison reads by its bits
	 * (PSSComparedPathExpression) and names a drawn field v of N bits: {v, v + 2^N}, the
	 * value the comparison reads for v from 0 on and for a negative v. Null for any other e.
	 *
	 * @param e          an operand of a comparison
	 * @param scope      the instance e is evaluated in
	 * @param isVariable the fields the solver draws
	 * @return the two forms, or null
	 */
	public static PSSLinear[] byBits(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable) {
		if (e.getClass() != PSSComparedPathExpression.class)
			return null;
		int width = ((PSSComparedPathExpression) e).readBits(scope);
		if (width == 0)
			return null;
		PSSInst inst = e.getInst(scope);
		if (!isVariable.test(inst))
			return null;
		PSSLinear v = ofInst(inst, isVariable);
		if (v == null)
			return null;
		return new PSSLinear[] { v, v.plus(constant(BigInteger.ONE.shiftLeft(width)), BigInteger.ONE) };
	}

	/**
	 * Returns the form of the scalar instance inst as a path to it gives it: the variable
	 * itself, or its current value when it is not a variable; null when it is not an
	 * int, bit or bool instance, or when it is read by a bit-select.
	 */
	public static PSSLinear ofInst(PSSInst inst, Predicate<PSSInst> isVariable) {
		return ofVariable(null, inst, isVariable, VALUE);
	}

	private static PSSLinear combine(PSSLinear l, PSSLinear r, BigInteger k) {
		return (l == null || r == null) ? null : l.plus(r, k);
	}

	private static PSSLinear ofValue(PSSExpression leaf, PSSVal v,
			BiFunction<PSSExpression, PSSVal, BigInteger> operand) {
		if (v instanceof PSSIntVal || v instanceof PSSBoolVal) {
			return ofLeaf(operand.apply(leaf, v));
		}
		return null;
	}

	/** The form of the constant c, null when c is null. */
	private static PSSLinear ofLeaf(BigInteger c) {
		return c == null ? null : constant(c);
	}

	private static PSSLinear ofVariable(PSSExpression leaf, PSSInst inst,
			Predicate<PSSInst> isVariable, BiFunction<PSSExpression, PSSVal, BigInteger> operand) {
		if (inst instanceof PSSIntInst) {
			PSSIntInst i = (PSSIntInst) inst;
			if (i.isAccessBitSelect()) {
				i.toVal();	// clears the bit-select that resolving the reference set
				return null;
			}
		} else if (!(inst instanceof PSSBoolInst)) {
			return null;
		}
		if (isVariable.test(inst)) {
			LinkedHashMap<PSSInst, BigInteger> t = new LinkedHashMap<PSSInst, BigInteger>();
			t.put(inst, BigInteger.ONE);
			return new PSSLinear(t, BigInteger.ZERO);
		}
		return ofLeaf(operand.apply(leaf, inst.toVal()));
	}

	/**
	 * Returns the values of a constant open range list (the right side of 'in'), or
	 * null when it is not constant: when its evaluation sees a variable
	 * (PSSPathReads.evalObserved), read by a bound or by an index of a path in a bound,
	 * which gives it other values in another draw. A list with a node that
	 * PSSPathReads.closed does not know, e.g. a conditional operator, may read instances
	 * that the evaluation does not report; it is evaluated once and counts as constant.
	 *
	 * @param e          the right side of 'in'
	 * @param scope      the instance e is evaluated in
	 * @param isVariable the fields the solver draws
	 * @return the values and ranges of the list, or null
	 */
	public static List<PSSVal> constantList(PSSExpression e, PSSInst scope, Predicate<PSSInst> isVariable) {
		if (!(e instanceof PSSOpenRangeListExpression)) {
			return null;
		}
		if (!PSSPathReads.closed(e)) {
			return e.eval(scope).getValList();
		}
		boolean[] reads_variable = { false };
		PSSVal v = PSSPathReads.evalObserved(e, scope, i -> reads_variable[0] |= i != null && isVariable.test(i));
		return reads_variable[0] ? null : v.getValList();
	}

	/**
	 * The bounds of each item of an open range list in linear form, as of(e, scope,
	 * isVariable) gives them, an expected type of expected (PSS 3.1 Section 18.3 a));
	 * a value item has one bound. Null when a bound has no linear form.
	 *
	 * @param list       the open range list
	 * @param scope      the instance the list is evaluated in
	 * @param isVariable the fields the solver draws
	 * @param expected   the left side of 'in'
	 * @return for each item, its low and high bound, or its value
	 */
	public static List<PSSLinear[]> rangeBounds(PSSOpenRangeListExpression list, PSSInst scope,
			Predicate<PSSInst> isVariable, PSSExpression expected) {
		List<PSSLinear[]> out = new ArrayList<PSSLinear[]>();
		for (PSSOpenRangeValueExpression item : list.getList()) {
			PSSLinear lo = of(PSSExpression.expecting(item.m_begin, expected, scope), scope, isVariable);
			PSSLinear hi = item.m_end == null ? null
					: of(PSSExpression.expecting(item.m_end, expected, scope), scope, isVariable);
			if (lo == null || (item.m_end != null && hi == null))
				return null;
			out.add(item.m_end == null ? new PSSLinear[] { lo } : new PSSLinear[] { lo, hi });
		}
		return out;
	}
}
