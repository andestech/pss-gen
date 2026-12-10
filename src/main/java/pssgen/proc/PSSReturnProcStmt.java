package pssgen.proc;

import pssgen.expr.PSSExpected;
import pssgen.expr.PSSNullExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSFunctionInst;
import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;
import pssgen.value.PSSVal;

public class PSSReturnProcStmt extends PSSProcStmt {

    PSSExpression m_expression = null;

    public PSSReturnProcStmt() {
    }

    public PSSReturnProcStmt(PSSExpression exp) {
        m_expression = exp;
        // PSS 3.1 Section 8.4.3: the return type of the function determines the expected
        // type of the expression.
        PSSExpected.attach(exp, PSSReturnProcStmt::returnType);
    }

    public PSSExpression getExpression() {
        return m_expression;
    }

    @Override
    public void eval(PSSInst inst) throws PSSReturnException {
        // PSS 3.1 Table 23: the operand is the source of an assignment to the return type
        if (m_expression != null)
            PSSNullExpression.checkAssigned(m_expression, returnType(inst));
        PSSVal res = m_expression == null ? null
                : PSSTyped.assign(m_expression, inst, returnType(inst));
        throw new PSSReturnException(res);
    }

    /** The return type of the function invocation that inst is in, or null. */
    private static PSSModel returnType(PSSInst inst) {
        for (PSSInst i = inst; i != null; i = i.getParent()) {
            if (i instanceof PSSFunctionInst)
                return ((PSSFunctionInst) i).getReturnType();
        }
        return null;
    }

    @Override
    public String getText() {
        return "return" + (m_expression == null ? "" : " " + m_expression.getText());
    }

    @Override
    public void dump(String indent) {
        System.out.println(indent + getText());
    }

    @Override
    public String toString() {
        return getText();
    }

}