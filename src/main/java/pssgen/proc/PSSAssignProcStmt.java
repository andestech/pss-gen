package pssgen.proc;

import pssgen.expr.PSSAggregateExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.inst.PSSConstWrite;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.model.PSSExecKind;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSAssignProcStmt extends PSSProcStmt {

	PSSRefPathExpression m_ref;
	String m_op;
	PSSExpression m_expression;

	public PSSAssignProcStmt(PSSRefPathExpression ref, String op, PSSExpression expression) {
		m_ref = ref;
		m_op = op;
		m_expression = expression;
	}

	@Override
	public void eval(PSSInst inst, PSSExecKind exec_kind) {
		// Report warning when assign value to a random variable in pre_solve block
		if (exec_kind == PSSExecKind.pre_solve) {
			PSSInst leftInst = m_ref.getInst(inst);
			// Assigning a whole rand list sets its size, which the solve keeps (PSS 3.1
			// Section 7.9.3.4); only its element values are drawn again.
			if (leftInst.isRandomable() && !(leftInst instanceof PSSListInst)) {
				inst.run().log().Warning("Assign to random variable in pre_solve block is meaningless: "
						+ m_ref.getText() + m_op + m_expression.getText());
			}
		}

		eval(inst);
	}

	public void eval(PSSInst inst) {
		PSSVal rightVal = (m_op.equals("=") ? PSSExpression.expecting(m_expression, m_ref, inst) : m_expression).eval(inst);
		PSSInst leftInst = m_ref.getInst(inst);

		if (PSSConstWrite.reports(leftInst, inst))
			PSSConstWrite.checkAssign(leftInst, m_ref.writtenText() + " " + m_op + " " + PSSExpression.writtenText(m_expression), inst,
				m_ref.firstInstance(inst));
		if (leftInst instanceof PSSRepeatProcStmt.Index)
			PSSMessage.Error("PSS 3.1 Section 20.7.6.1 (c)", "The index variable '" + leftInst.getId()
				+ "' of a repeat statement is read-only and shall not be changed within the loop body: '"
				+ m_ref.writtenText() + " " + m_op + " " + PSSExpression.writtenText(m_expression) + "'");
		if (leftInst.isReadOnly())
			PSSMessage.Error("", m_ref.getText() + " is read-only");

		/* Special treatment of empty aggregate literal */
		if (m_expression instanceof PSSAggregateExpression
				&& ((PSSAggregateExpression) m_expression).isEmpty()) {
			PSSVal empty = leftInst.emptyCollectionVal();
			if (empty != null) {
				rightVal = empty;
			}
		}


		/** Get LHS value for self assignment */
		PSSVal leftVal = null;
		if (m_op.matches("[+-<>|&]+=")) {
			if (leftInst instanceof PSSIntInst) {
				PSSIntVal index_backup = ((PSSIntInst)leftInst).getBitSelect();
				leftVal = m_ref.eval(inst);
				leftInst = ((PSSIntInst)leftInst).indexOf(index_backup);
			} else {
				leftVal = m_ref.eval(inst);
			}
		}

		switch(m_op) {
			case "=":
				m_ref.assign(inst, rightVal);
				break;

			case "+=":
				m_ref.assign(inst, leftVal.Add(rightVal));
				break;

			case "-=":
				m_ref.assign(inst, leftVal.Sub(rightVal));
				break;

			case "<<=":
				m_ref.assign(inst, leftVal.LeftShift(rightVal, inst.run().log()));
				break;

			case ">>=":
				m_ref.assign(inst, leftVal.RightShift(rightVal));
				break;

			case "|=":
				m_ref.assign(inst, leftVal.BitwiseOr(rightVal));
				break;

			case "&=":
				m_ref.assign(inst, leftVal.BitwiseAnd(rightVal));
				break;

			default:
				PSSMessage.Error("", m_op + " is not an assign_op.");
		}

	}

	public void dump(String indent) {
		System.out.println(indent + m_ref + m_op + m_expression.getText());
	}
}
