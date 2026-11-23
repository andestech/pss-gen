package pssgen.model;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSLiterals;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSIAggregate;

/**
 * A {@code PSSArrayModel} is an array data type.
 */
public class PSSArrayModel extends PSSModel implements PSSIAggregate {

	/** the data type of array elements */
	PSSModel m_elem_type_model;

	/** the array size */
	PSSExpression m_size_exp;

	/**
	 * Constructs this array data type.
	 *
	 * @param type_model the data type of array elements
	 * @param size_exp   the array size
	 */
	public PSSArrayModel(PSSModel type_model, PSSExpression size_exp) {
		super("array<" + type_model.getText() + ", " + size_exp.getText() + ">");
		m_elem_type_model = type_model;
		m_size_exp = size_exp;

	}

	/**
	 * Two array types are compatible when their element types are, and their sizes are
	 * equal when both are built of literals and operators. A named size is not evaluated
	 * (see hasNamedSize), so it is not compared.
	 */
	@Override
	public boolean isCompatible(PSSModel model) {
		if (model instanceof PSSArrayModel) {
			PSSArrayModel m = (PSSArrayModel) model;
			return getElementTypeModel().isCompatible(m.getElementTypeModel())
					&& (hasNamedSize() || m.hasNamedSize() || getArraySize() == m.getArraySize());
		} else if (model instanceof PSSListModel) {
			// A list literal may be assigned to an array
			PSSListModel m = (PSSListModel) model;
			return getElementTypeModel().isCompatible(m.getElementTypeModel());
		}
		return false;
	}

	/**
	 * Returns {@code true} when the size expression of this type is not built of the kinds
	 * of literals and operators that PSSLiterals.only lists, as in {@code array<int, N>},
	 * {@code array<int, 1 << 2>}, {@code array<int, 2 ** 2>} or
	 * {@code array<int, (int) (1 + 2)>}. getArraySize evaluates the size without a context,
	 * and such a size has no value without one: a name resolves only in the scope where
	 * the type is used, a left shift reads the run of its context, the evaluation of a
	 * cast of an operand other than a literal stops unless the operand reads an instance,
	 * and '**' has no evaluation. So such a size is not evaluated where a type is
	 * compared or a value is given to a parameter or returned. The test looks at the
	 * expression only.
	 *
	 * @return {@code true} when the size is not built of literals and operators only
	 */
	public boolean hasNamedSize() {
		return !PSSLiterals.only(m_size_exp);
	}

	/**
	 * Returns the data type of array elements.
	 *
	 * @return the data type of array elements
	 */
	public PSSModel getElementTypeModel() {
		return m_elem_type_model;
	}

	/**
	 * Returns the array size, the size expression evaluated without a context as a
	 * self-determined expression (PSS 3.1 Section 8.7.1).
	 *
	 * @return the array size
	 */
	public int getArraySize() {
		return PSSTyped.value(m_size_exp, null).toInt();
	}

	@Override
	public PSSArrayInst declInst(String id, boolean rand) {
		return new PSSArrayInst(id, this, rand);
	}

	@Override
	public String getText() {
		return getId();
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + getText());
	}

}
