package pssgen.expr;

import java.util.function.UnaryOperator;

import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSIAggregate;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.solver.PSSDomain;
import pssgen.solver.PSSIntDomain;

/**
 * The bits of a field that the left operand of a comparison in a constraint selects (PSS
 * 3.1 Section 8.6.1), and the domain the comparison leaves the field: a comparison of a
 * bit-select or part-select constrains the selected bits, not the value of the field. A
 * comparison that reads a whole signed field by its bits (Section 8.7.1) constrains these
 * bits in the same way.
 */
final class PSSSelectedBits {

	private PSSSelectedBits() {
	}

	/**
	 * The bits {msb, lsb} of the field inst that left selects, or null when left is the
	 * whole field. inst is what left.getInst(var) has just returned: a bit-select is
	 * recorded on the field by that call (PSSIntInst.indexOf) and is taken from it here,
	 * before another expression reads the field.
	 */
	static int[] of(PSSExpression left, PSSInst inst, PSSInst var) {
		if (inst instanceof PSSIntInst) {
			int bit = ((PSSIntInst) inst).takeBitSelect();
			if (bit >= 0)
				return new int[] { bit, bit };
		}
		return left.partSelect(var);
	}

	/**
	 * The domain of the field inst under a comparison that narrow applies: the domain of
	 * the field narrowed by narrow when bits is null, else that domain with the selected
	 * bits in the values that narrow leaves of all values of these bits. Null when the
	 * comparison narrows nothing here and the evaluation of the constraint decides on it:
	 * inst is an aggregate, which has the domains of its parts and none of its own (see
	 * PSSEqualExpression.narrowParts for '=='), or the bits are not bits of an integer
	 * field.
	 * <p>
	 * A whole field of a signed integer type that the comparison reads by its bits (see
	 * PSSComparedPathExpression) is narrowed by the bits of its values: narrow applies to
	 * these bits as unsigned numbers, and the field keeps the values whose bits remain.
	 *
	 * @param left   the left operand of the comparison
	 * @param inst   the field left names, as left.getInst(var) gives it
	 * @param bits   the bits that left selects, as of gives them
	 * @param var    the instance the comparison is evaluated in
	 * @param narrow the comparison, applied to a domain
	 * @return the domain of the field, or null
	 */
	static PSSDomain narrow(PSSExpression left, PSSInst inst, int[] bits, PSSInst var,
			UnaryOperator<PSSDomain> narrow) {
		if (inst instanceof PSSIAggregate)
			return null;
		if (bits == null && left instanceof PSSComparedPathExpression && inst instanceof PSSIntInst
				&& !(inst instanceof PSSEnumInst) && ((PSSIntInst) inst).isSigned()) {
			int width = ((PSSComparedPathExpression) left).readBits(var);
			if (width > 0)
				return ((PSSIntDomain) narrow.apply(((PSSIntInst) inst).getInitDomain().bitsOf(width))).signedOf(width);
		}
		if (bits == null)
			return narrow.apply(inst.getInitDomain());
		if (!(inst instanceof PSSIntInst) || inst instanceof PSSEnumInst)
			return null;
		PSSIntInst field = (PSSIntInst) inst;
		int msb = bits[0];
		int lsb = bits[1];
		if (lsb < 0 || msb < lsb || msb >= field.getWidth())
			return null;
		PSSIntDomain values = (PSSIntDomain) narrow.apply(new PSSIntDomain(msb - lsb + 1, false));
		if (values.isEmpty())
			return new PSSIntDomain();
		return field.getInitDomain().withSelect(field.getWidth(), field.isSigned(), msb, lsb, values);
	}
}
