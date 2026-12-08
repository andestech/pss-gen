package pssgen.proc;

import java.util.ArrayList;

import pssgen.expr.PSSExpected;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

public class PSSDataDeclProcStmt extends PSSProcStmt {

	PSSModel m_type;
	ArrayList<PSSDataInstProcStmt> m_list;

	public PSSDataDeclProcStmt(PSSModel type) {
		m_type = type;
		m_list = new ArrayList<PSSDataInstProcStmt>();
	}

    @Override
	public void eval(PSSInst inst) {
		for (int i = 0; i < m_list.size(); i++) {
			PSSDataInstProcStmt item = m_list.get(i);

			// Check if item.m_id is already declared in the same scope.
			if (PSSScope.resolve(inst, item.m_id, PSSScope.Context.LOCAL_REDECLARATION) != null) {
				PSSMessage.Error("PSSDataDeclProcStmt", item.m_id + " is redeclared in the same scope.");
			}

            // Declare Procedural Data Inst
            PSSInst child_inst = item.declProcDataInst(inst, m_type, false);
            if (item.m_init_exp != null) {
                // PSS 3.1 Section 8.3: the initializer is the source of an assignment to
                // the declared type
                PSSModel type = item.m_dim == null ? m_type : new PSSArrayModel(m_type, item.m_dim);
                PSSVal init_val = PSSTyped.assign(item.m_init_exp, inst, type);
                // The instance joins the scope only after the store, so it reaches the
                // run for the [INT-OVERFLOW] warning of the store directly.
                PSSRun run = inst.runOrNull();
                if (run != null && run.warnsIntOverflow())
                    child_inst.setRun(run);
                child_inst.assign(init_val);
            }
            inst.addInst(child_inst);
		}
	}

	public void addInst(PSSDataInstProcStmt stmt) {
		m_list.add(stmt);
		// PSS 3.1 Section 8.4.3: the initializer is the source of an assignment to the
		// declared type.
		PSSExpected.attach(stmt.m_init_exp, scope -> stmt.m_dim == null ? m_type : new PSSArrayModel(m_type, stmt.m_dim));
	}

    @Override
    public void dump(String indent) {
        for (int i = 0; i < m_list.size(); i++) {
            PSSDataInstProcStmt item = m_list.get(i);
            System.out.println(indent + m_type + " " + item.getText());
        }
    }

}
