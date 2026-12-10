package pssgen.expr;

import pssgen.inst.PSSInst;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A path without a part-select that is itself an operand of a comparison (see
 * PSSComparisonContext, which places the node). A path of a signed integer type under a
 * comparison evaluated at an unsigned integer type is converted to that type: PSS 3.1
 * Section 8.7.1 zero-extends the bits of its value, so with the int[8] s of value -1,
 * s == 8'hFF holds, and s &gt; 8'h01 holds for every negative s. eval gives the bits of a
 * negative value as an unsigned value there, and the value of the path anywhere else. A
 * constraint narrows such a field by the bits of its values (PSSSelectedBits.narrow); a
 * drawn field read so has no linear form (PSSLinear), and the propagator takes it as v
 * from 0 on and v + 2^N below 0 (PSSLinear.byBits). Every other query, the typed
 * evaluation (selfType, evalAt) among them, is that of the path.
 */
public final class PSSComparedPathExpression extends PSSRefPathExpression {

	/** the comparison the path is an operand of */
	private final PSSComparisonContext m_context;

	/**
	 * @param path    a path without a part-select
	 * @param context the comparison the path is an operand of
	 */
	PSSComparedPathExpression(PSSRefPathExpression path, PSSComparisonContext context) {
		super(path.getTypeIdentifierElems(), path.getRefPath(), null, null);
		m_context = context;
	}

	/**
	 * The bit size of the path when the comparison reads it by its bits in scope: the path
	 * is of a signed integer type and the comparison is evaluated at an unsigned integer
	 * type. 0 otherwise.
	 *
	 * @param scope the instance the comparison is evaluated in
	 * @return the bit size of the path, or 0
	 */
	int readBits(PSSInst scope) {
		PSSExprType t = selfType(scope);
		return t.isInt() && t.isSigned() && m_context.unsigned(scope) ? t.width() : 0;
	}

	/** See the class comment. */
	@Override
	public PSSVal eval(PSSInst var) {
		PSSVal v = super.eval(var);
		if (!(v instanceof PSSIntVal) || v.toBigInteger().signum() >= 0)
			return v;
		int width = readBits(var);
		return width == 0 ? v : PSSComparisonContext.bits(v.toBigInteger(), width);
	}
}
