package pssgen.inst;

import java.math.*;

import pssgen.solver.PSSDomain;
import pssgen.solver.PSSIntDomain;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSIntInst extends PSSInst implements PSSIScalarInst {

	PSSIntVal m_val;

	int m_width;

	boolean m_sign;

	PSSIntDomain m_domain; // Solution domain

	int m_BitSelect;	// Bit-selects

	/** set by holdValuesAsGiven(): a store keeps the value instead of converting it */
	private boolean m_as_given;

	public PSSIntInst(String id, boolean rand, int width, boolean sign) {
		super(id, "int", rand);
		// PSS 3.1 Section 7.2.1 b): the default value of the integer types is 0
		m_val = new PSSIntVal(0, width, sign);
		m_width = width;
		m_sign = sign;
		m_domain = new PSSIntDomain(width, sign);
		m_BitSelect = -1;	// clear mask
	}

	/**
	 * An instance that starts with the value initial instead of 0: the default value of
	 * a type whose domain does not include 0 (PSS 3.1 Section 7.2.1 d), see PSSIntModel).
	 *
	 * @param initial a value of the type
	 */
	public PSSIntInst(String id, boolean rand, int width, boolean sign, BigInteger initial) {
		this(id, rand, width, sign);
		m_val = new PSSIntVal(initial, width, sign);
	}

	public PSSIntDomain getInitDomain() {
		return new PSSIntDomain(m_width, m_sign);
	}

	public PSSVal toVal () {
		PSSVal ret = (0 <= m_BitSelect) ? m_val.extract(m_BitSelect, m_BitSelect) : m_val;
		m_BitSelect = -1;	// clear mask
		return ret;
	}

	@Override
	public PSSInst indexOf (PSSVal index) {
		int i = index.toInt();
		// PSS 3.1 Section 8.6.1: no bit at or past the width. A path reports the index with
		// its location before it comes here (PSSMemberPathElemExpression); -1 selects no
		// bit, the state getBitSelect() gives back for a field without a select.
		if (i >= m_width) {
			String errObj = "'" + getHierarchyId() + "[" + index.getText() + "]" + "'";
			String errMsg = "Bit-selects access out-of-bounds bit index.";
			String errExt = "sizeof(" + getHierarchyId() + ") = " + m_width;
			PSSMessage.Error("ILLEGAL USAGE", errObj + " " + errMsg + " //" + errExt);
		}

		m_BitSelect = i;	// set mask
		return this;
	}

	public boolean isAccessBitSelect () {
		return (0 <= m_BitSelect);
	}

	public PSSIntVal getBitSelect () {
		return new PSSIntVal(m_BitSelect);
	}

	/** The bit that indexOf selected for the next read or assignment, or -1 for none; the selection is cleared. */
	public int takeBitSelect() {
		int bit = m_BitSelect;
		m_BitSelect = -1;
		return bit;
	}

	public boolean validate() {
		if (!m_domain.InRange(m_val).toBool()) {
			return false;
		}
		return true;
	}

	public void randomize() {
		if (isRand()) {
			boolean validated = false;
			int retry = 0;

			while (!validated) {
				run().random().limitRetry(retry);
				randomize_one();
				validated = validate();
				retry++;
			}
			// PSSMessage.Debug("randomize iteration: " + getHierarchyId() + " = " + String.valueOf(retry));
			setInitialized(true);
		}
	}

	public void randomize_one() {
		PSSRun run = run();
		BigInteger rand_val = m_domain.random(run.random()).toBigInteger();
		m_val = new PSSIntVal(rand_val);
		if (run.log().isPrintRandEn()) run.log().Debug("randomize_one: '" + getHierarchyId() + "' = " + m_val.toInt());
	}

	public void assignDomain(PSSDomain domain) {
		m_domain = (PSSIntDomain) domain;
		if (m_domain.isEmpty()) {
			PSSMessage.Error("OVERCONSTRAINT", "'" + getMessageId() + "' is over-constrained");
		}
	}

	@Override
	public PSSDomain getDomain() {
		return m_domain;
	}

	@Override
	public void restoreDomain(PSSDomain domain) {
		m_domain = (PSSIntDomain) domain;
	}

	public void assign(PSSVal val) {
		setInitialized(true);
		if (m_BitSelect != -1) {
			PSSVal result;
			if (val.toBigInteger().testBit(0)) {
				result = m_val.BitwiseOr(BigInteger.ONE.shiftLeft(m_BitSelect));
			} else {
				PSSVal mask = m_val.BitwiseAnd(BigInteger.ONE.shiftLeft(m_BitSelect));
				result = m_val.BitwiseXor(mask);
			}
			m_BitSelect = -1;	// clear mask
			assignBits(result);
			return;
		}
		BigInteger v = val.toBigInteger();
		BigInteger stored = m_as_given ? v : convert(v, m_width, m_sign);
		if (!stored.equals(v))
			reportNarrowed(val, v, stored);
		m_val = new PSSIntVal(stored, m_width, m_sign);
	}

	/**
	 * Stores the value whose low bits are the bits this field is to hold: the value of
	 * the field rebuilt with a bit-select or a part-select of it written, as a value
	 * without a sign, so a bit written at the top of a signed field is its sign bit, not a
	 * value the store narrows.
	 *
	 * @param bits the value
	 */
	public void assignBits(PSSVal bits) {
		setInitialized(true);
		BigInteger v = bits.toBigInteger();
		m_val = new PSSIntVal(m_as_given ? v : convert(v, m_width, m_sign), m_width, m_sign);
	}

	/**
	 * Reports, with -warn_int_overflow, a store of v, the value of val, that keeps stored
	 * (see PSSRun.intOverflow). The store is not reported when it keeps the value the
	 * expression has on integers of unlimited size (see PSSIntVal.withUnbounded).
	 */
	private void reportNarrowed(PSSVal val, BigInteger v, BigInteger stored) {
		PSSRun run = runOrNull();
		if (run == null || !run.warnsIntOverflow())
			return;
		if (val instanceof PSSIntVal && stored.equals(((PSSIntVal) val).unbounded()))
			return;
		String target = storeTarget() + " (" + (m_sign ? "int" : "bit") + "[" + m_width + "])";
		run.intOverflow("store " + target, "the store into " + target + " keeps " + stored + " of the value " + v);
	}

	/**
	 * This instance as a reportNarrowed message names it: a constant by its name, the
	 * value of a map, which has no name of its own, by its map, a parameter and the
	 * value of a function by the call (see PSSRefInst), any other by its path.
	 */
	private String storeTarget() {
		if (isConstValue())
			return "'" + constOf() + "'";
		PSSInst c = getContainer();
		if (getId().isEmpty() && c != null)
			return "an element of '" + c.getWarningPath() + "'";
		if (c instanceof PSSFunctionInst) {
			PSSFunctionInst f = (PSSFunctionInst) c;
			if (f.isResult(this))
				return "the value returned by '" + f.callText() + "'";
			if (f.isFormal(this))
				return "parameter '" + getId() + "' of '" + f.callText() + "'";
		}
		return "'" + getWarningPath() + "'";
	}

	@Override
	public void holdValuesAsGiven() {
		m_as_given = true;
	}

	/**
	 * The value val takes in a target of width bits, signed if sign (PSS 3.1 Section 8.7.2):
	 * the low width bits of val, read as two's complement when the target is signed. A value
	 * within the range of the target is kept. A target of width 0 has no bits and holds 0.
	 */
	public static BigInteger convert(BigInteger val, int width, boolean sign) {
		if (width <= 0)
			return BigInteger.ZERO;
		if (sign ? val.bitLength() < width : val.signum() >= 0 && val.bitLength() <= width)
			return val;
		BigInteger bits = val.and(BigInteger.ONE.shiftLeft(width).subtract(BigInteger.ONE));
		return sign && bits.testBit(width - 1) ? bits.subtract(BigInteger.ONE.shiftLeft(width)) : bits;
	}

	public String toTargetCode() {
		PSSVal val = toVal();
		PSSIntVal intVal = new PSSIntVal(val.toBigInteger());
		return intVal.toTargetCode();
	}

	public void dump(String indent) {
		System.out.println(indent + getId() + " <" + getType() + ">" + "\"" + m_val.getText() + "\"");
	}

	/** The bit size this instance is declared with. */
	public int getWidth() {
		return m_width;
	}

	/** True when this instance is declared signed. */
	public boolean isSigned() {
		return m_sign;
	}

	/**
	 * True when a store keeps the value as given (see holdValuesAsGiven) instead of
	 * converting it to the width and signedness of this instance, so the value held may
	 * lie outside them.
	 */
	@Override
	public boolean holdsValuesAsGiven() {
		return m_as_given;
	}

	/**
	 * True when the width and signedness this instance is declared with are the type of
	 * its value (PSS 3.1 Table 21, "as declared"): an int or bit field, local or
	 * parameter, of the exact class PSSIntInst, that does not hold values as given. An
	 * enum field or item, whose type is an enum type, and any other subclass are false,
	 * unless the subclass overrides this method.
	 *
	 * @return whether the declared width and signedness are the type of the value
	 */
	public boolean hasDeclaredType() {
		return getClass() == PSSIntInst.class && !m_as_given;
	}

}
