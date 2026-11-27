package pssgen.expr;

import pssgen.inst.PSSInst;
import pssgen.model.PSSIntModel;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * A sized signed number whose value is negative, such as 8'sh80 (PSS 3.1 Section 4.6.1:
 * -128), where it is an operand of a comparison (see PSSComparisonContext, which places
 * the node). This node is where a constraint reads the number: eval gives its bits as an
 * unsigned value when the comparison is evaluated at an unsigned integer type, so 8'sh80
 * is 128 next to an unsigned operand, and the value of the number when that type is signed
 * or is no integer type. The typed evaluation (selfType, evalAt) and every other query are
 * those of the literal.
 */
public final class PSSSignedNumberExpression extends PSSPrimaryExpression {

	/** the comparison the number is an operand of */
	private final PSSComparisonContext m_context;

	/** the bits of the number as an unsigned value; made when first read */
	private PSSIntVal m_unsigned;

	/**
	 * @param val     the value of the number, negative and of a signed integer type
	 * @param context the comparison the number is an operand of
	 */
	PSSSignedNumberExpression(PSSVal val, PSSComparisonContext context) {
		super(val);
		m_context = context;
	}

	/** See the class comment. */
	@Override
	public PSSVal eval(PSSInst var) {
		if (!m_context.unsigned(var))
			return m_val;
		if (m_unsigned == null)
			m_unsigned = PSSComparisonContext.bits(m_val.toBigInteger(),
				((PSSIntModel) m_val.getTypeModel()).getSize());
		return m_unsigned;
	}
}
