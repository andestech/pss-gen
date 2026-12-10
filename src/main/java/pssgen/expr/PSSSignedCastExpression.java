package pssgen.expr;

import pssgen.inst.PSSInst;
import pssgen.model.PSSIntModel;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A cast to a signed integer type, such as (int[8]) 200 (PSS 3.1 Section 7.12.1 d): -56),
 * where it is an operand of a comparison (see PSSComparisonContext, which places the
 * node). This node is where a constraint reads the cast: eval gives the bits of a negative
 * result as an unsigned value when the comparison is evaluated at an unsigned integer type,
 * so (int[8]) 200 is 200 next to an unsigned operand, and the value of the cast when that
 * type is signed or is no integer type. The typed evaluation (selfType, evalAt) and every
 * other query are those of the cast.
 */
public final class PSSSignedCastExpression extends PSSCastExpression {

	/** the comparison the cast is an operand of */
	private final PSSComparisonContext m_context;

	/**
	 * @param cast    a cast to a signed integer type
	 * @param context the comparison the cast is an operand of
	 */
	PSSSignedCastExpression(PSSCastExpression cast, PSSComparisonContext context) {
		super(cast);
		m_context = context;
	}

	/** See the class comment. */
	@Override
	public PSSVal eval(PSSInst var) {
		PSSVal v = super.eval(var);
		if (v instanceof PSSIntVal && v.toBigInteger().signum() < 0 && m_context.unsigned(var))
			return PSSComparisonContext.bits(v.toBigInteger(), ((PSSIntModel) m_lhs_casting_type).getSize());
		return v;
	}
}
