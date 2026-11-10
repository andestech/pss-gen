package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSActionModel;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.util.PSSMessage;

public class PSSTraversalActivity extends PSSActivity {

	private PSSConstraintList m_constraint;
	private PSSConstraintList m_default_constraint;
	String m_handle_id;
	String m_type_id;
	PSSActionInst m_handle_var;

	public PSSTraversalActivity(String handle_id, String type_id) {
		super();
		m_handle_id = handle_id;
		m_type_id = type_id;
		m_constraint = new PSSConstraintList();
		m_default_constraint = new PSSConstraintList();
		m_handle_var = null;
	}
	public PSSConstraint addConstraint(PSSConstraint node) {
		m_constraint.add(node);
		node.setParent(this);
		return node;
	}
	public PSSConstraint addDefaultConstraint(PSSConstraint node) {
		m_default_constraint.add(node);
		node.setParent(this);
		return node;
	}
	public void evalActivity(PSSInst inst) {
		if (m_handle_id.length() > 0) {
			evalNamedActivity(inst);
		}
		else {
			evalAnonymousActivity(inst);
		}
	}
	public void evalAnonymousActivity(PSSInst inst) {
		PSSActionModel sub_action_decl = (PSSActionModel) findDeclaration(m_type_id);
		if (sub_action_decl == null) {
			PSSMessage.Error("TRAVERSAL", "Cannot find type declaration '" + m_type_id + "'");
		}

		// Create Inst
		PSSActionInst handle_var = sub_action_decl.declInst(true);
		inst.addInst(handle_var);
		handle_var.addConstraint(m_constraint);
		handle_var.addDefaultConstraint(m_default_constraint);

		inst.addSequentialTraversal(handle_var);
	}

	public void evalNamedActivity(PSSInst inst) {
		// Find child action inst
		m_handle_var = (PSSActionInst) inst.findInstance(m_handle_id, PSSScope.Context.TRAVERSAL_HANDLE);
		if (m_handle_var == null) {
			String hidden = inst.hiddenByTraversal(m_handle_id, PSSScope.Context.TRAVERSAL_HANDLE);
			if (hidden != null)
				PSSMessage.Error("PSS 2.0 Section 21.3", hidden);
			PSSMessage.Error("TRAVERSAL", "Cannot action handle '" + m_handle_id + "'");
		}
		m_handle_var = m_handle_var.recordTraversal();

		// Add inline constraint
		m_handle_var.addConstraint(m_constraint);
		m_handle_var.addDefaultConstraint(m_default_constraint);

		inst.addSequentialTraversal(m_handle_var);
	}

	//public void executeActivity(PSSActionInst inst) {
	//	// Traverse SubAction
	//	PSSAction action_decl = (PSSAction) m_handle_var.m_type_decl;
	//	action_decl.execute(m_handle_var);
	//}

	public void dump(String indent) {
		if (m_constraint.size() == 0) {
			System.out.println(indent + m_handle_id);
		}
		else {
			System.out.println(indent + m_handle_id + " with {");
			for (int i=0; i<m_constraint.size(); i++) {
				PSSConstraint c= m_constraint.get(i);
				c.dump(indent + "\t");
			}
			System.out.println(indent + "}");
		}
	}

	public final PSSConstraintList getConstraint() {
		return m_constraint;
	}

	public final PSSConstraintList getDefaultConstraint() {
		return m_default_constraint;
	}
}
