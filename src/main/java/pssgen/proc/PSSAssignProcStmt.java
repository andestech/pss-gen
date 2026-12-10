package pssgen.proc;

import java.util.regex.Pattern;

import pssgen.expr.PSSAggregateExpression;
import pssgen.expr.PSSExprType;
import pssgen.expr.PSSExpected;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSMemberPathElemExpression;
import pssgen.expr.PSSNullExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSConstWrite;
import pssgen.inst.PSSForeachWrite;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSListInst;
import pssgen.model.PSSExecKind;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSAssignProcStmt extends PSSProcStmt {

	/** an assign_op that reads its target; compiled once, not at each assignment */
	private static final Pattern COMPOUND = Pattern.compile("[+-<>|&]+=");

	PSSRefPathExpression m_ref;
	String m_op;
	PSSExpression m_expression;

	public PSSAssignProcStmt(PSSRefPathExpression ref, String op, PSSExpression expression) {
		m_ref = ref;
		m_op = op;
		m_expression = expression;
		if (op.equals("=")) {
			ref.addsKey();
			// PSS 3.1 Section 8.4.3: the left-hand side determines the expected type of
			// the right-hand side.
			PSSExpected.attach(expression, scope -> PSSExpected.typeOf(ref, scope));
		}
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
		// PSS 3.1 Sections 8.3 and 8.7.2: the right-hand side is the source of an
		// assignment to the left-hand side; x op= e is x = x op (e), evaluated at the type
		// compound_type, which, with the type of x, is known before anything is evaluated.
		// e is evaluated first (in x = e after the bounds that type a part-select x, see
		// assignPath), then x is resolved and read, then the result is stored at x's type.
		// null makes a reference refer to no entity: the reference itself is the target,
		// not the entity it refers to.
		PSSInst nullTarget = null;
		if (m_expression instanceof PSSNullExpression) {
			nullTarget = PSSMemberPathElemExpression.declaredInst(m_ref, inst);
			PSSNullExpression.checkAssigned(m_expression, nullTarget.getTypeModel());
		}
		PSSExprType left_type = m_op.equals("=") ? PSSExprType.NONE : m_ref.selfType(inst);
		PSSExprType compound_type = m_op.equals("=") ? PSSExprType.NONE
				: PSSTyped.compoundType(m_op, left_type, m_expression, inst);
		PSSVal rightVal;
		if (m_op.equals("="))
			rightVal = PSSTyped.assignPath(m_expression, inst, m_ref);
		else if (compound_type.isInt())
			rightVal = PSSTyped.compoundOperand(m_op, m_expression, inst, compound_type, left_type);
		else
			rightVal = m_expression.eval(inst);
		PSSInst leftInst = m_ref.getInst(inst);

		if (PSSConstWrite.inConstParameterBody(inst)) {
			PSSInst first = m_ref.firstInstance(inst);
			if (PSSConstWrite.constParameter(first) != null)
				PSSConstWrite.checkConstParameterAssign(leftInst, m_ref.writtenText() + " " + m_op + " "
					+ PSSExpression.writtenText(m_expression), first);
		}
		if (PSSConstWrite.reports(leftInst, inst))
			PSSConstWrite.checkAssign(leftInst, m_ref.writtenText() + " " + m_op + " " + PSSExpression.writtenText(m_expression), inst);
		if (leftInst instanceof PSSRepeatProcStmt.Index)
			PSSMessage.Error("PSS 3.1 Section 20.7.6.1 (c)", "The index variable '" + leftInst.getId()
				+ "' of a repeat statement is read-only and shall not be changed within the loop body: '"
				+ m_ref.writtenText() + " " + m_op + " " + PSSExpression.writtenText(m_expression) + "'");
		PSSForeachWrite.check(leftInst, m_ref.writtenText() + " " + m_op + " "
				+ PSSExpression.writtenText(m_expression), () -> m_ref.firstInstance(inst));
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
		if (COMPOUND.matcher(m_op).matches()) {
			if (leftInst instanceof PSSIntInst) {
				PSSIntVal index_backup = ((PSSIntInst)leftInst).getBitSelect();
				leftVal = m_ref.eval(inst);
				leftInst = ((PSSIntInst)leftInst).indexOf(index_backup);
			} else {
				leftVal = m_ref.eval(inst);
			}
		}

		if (compound_type.isInt()) {
			m_ref.assign(inst,
					PSSTyped.compound(m_op, leftVal, left_type, rightVal, compound_type, inst,
							() -> m_ref.writtenText(), m_expression,
							() -> m_ref.writtenText() + " " + m_op + " " + PSSExpression.writtenText(m_expression)));
			return;
		}

		switch(m_op) {
			case "=":
				if (nullTarget != null)
					nullTarget.assign(rightVal);
				else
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
