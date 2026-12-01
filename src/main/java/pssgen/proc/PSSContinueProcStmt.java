package pssgen.proc;

import pssgen.inst.PSSInst;

public class PSSContinueProcStmt extends PSSProcStmt {

    @Override
    public void eval(PSSInst inst) throws PSSContinueException {
        throw new PSSContinueException(getWhere());
    }

    @Override
    public String getText() {
        return "continue";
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
