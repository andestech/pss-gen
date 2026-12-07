package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInitializer;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSRefInst;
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
	/** True when the handle is followed by an index; not part of the model. */
	private transient boolean m_indexed;
	/**
	 * The message that stops a traversal of an action handle array, with the location
	 * and text of the statement; not part of the model.
	 */
	private transient String m_array_traversal;
	/** the action initializer list of the statement, or null when it has none */
	private List<PSSActionInitializer> m_initializers;
	/** "file:line:col: " of the action type name, or "" */
	private transient String m_where = "";

	/**
	 * A traversal of the handle handle_id, or of the action type type_id when handle_id
	 * is empty. PSSGen does not traverse an action handle array (PSS 3.1 Section 11.3.2),
	 * as a whole, through a foreach iterator or by element; whether a handle names one is
	 * known only when the traversal is evaluated, so a traversal of a handle carries the
	 * message that stops the run then.
	 *
	 * @param handle_id the handle name, or empty
	 * @param type_id the action type name, or empty
	 * @param indexed true when the handle is followed by an index
	 * @param array_traversal the message for a traversal of an action handle array, with
	 *        the location of the statement; null for an action type
	 */
	public PSSTraversalActivity(String handle_id, String type_id, boolean indexed, String array_traversal) {
		super();
		m_handle_id = handle_id;
		m_type_id = type_id;
		m_indexed = indexed;
		m_array_traversal = array_traversal;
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
	/**
	 * Gives the statement its action initializer list (PSS 3.1 Section 11.3.1.2).
	 *
	 * @param init the list, or null
	 */
	public void setInitializers(List<PSSActionInitializer> init) {
		m_initializers = init;
	}

	public void evalActivity(PSSInst inst) {
		if (m_handle_id.length() > 0) {
			evalNamedActivity(inst);
		}
		else {
			evalAnonymousActivity(inst);
		}
	}
	/**
	 * Records where the action type name of this traversal is written, which the error
	 * for a name that names no declaration starts with.
	 *
	 * @param where "file:line:col: " of the name, or ""
	 */
	public void setWhere(String where) {
		m_where = where;
	}

	public void evalAnonymousActivity(PSSInst inst) {
		PSSActionModel sub_action_decl = (PSSActionModel) findDeclaration(m_type_id);
		if (sub_action_decl == null) {
			PSSMessage.Error("PSS 3.1 Section 18.3", m_where + typeNotDeclared(m_type_id, null));
		}

		// Create Inst
		PSSActionInst handle_var = sub_action_decl.declInst(true);
		inst.addInst(handle_var);
		handle_var.addConstraint(m_constraint);
		handle_var.addDefaultConstraint(m_default_constraint);
		handle_var.setTraversalInitializers(m_initializers);

		inst.addSequentialTraversal(handle_var);
	}

	public void evalNamedActivity(PSSInst inst) {
		// Find child action inst
		PSSInst handle = inst.findInstance(m_handle_id, PSSScope.Context.TRAVERSAL_HANDLE);
		// An index is legal only on an action handle array, so an indexed handle that names
		// no array gets the same message.
		if (handle != null && (m_indexed || isHandleArray(handle)))
			PSSMessage.Error("UNSUPPORTED", m_array_traversal);
		if (handle != null && !(handle instanceof PSSActionInst))
			PSSMessage.Error("PSS 3.1 Section 11.3.1", "A traversal statement names an action handle or an action"
					+ " type: '" + m_handle_id + "' is a field that is not an action handle");
		m_handle_var = (PSSActionInst) handle;
		if (m_handle_var == null) {
			String hidden = inst.hiddenByTraversal(m_handle_id, PSSScope.Context.TRAVERSAL_HANDLE);
			if (hidden != null)
				PSSMessage.Error("PSS 3.1 Section 18.3", hidden);
			PSSMessage.Error("TRAVERSAL", "Cannot action handle '" + m_handle_id + "'");
		}
		m_handle_var = m_handle_var.recordTraversal();
		m_handle_var.setTraversalScope(inst);

		// Add inline constraint
		m_handle_var.addConstraint(m_constraint);
		m_handle_var.addDefaultConstraint(m_default_constraint);
		m_handle_var.setTraversalInitializers(m_initializers);

		inst.addSequentialTraversal(m_handle_var);
	}

	/**
	 * True when handle is an array of action handles, or a foreach iterator that refers
	 * to an element of one: an action handle array, whole or by element.
	 */
	private static boolean isHandleArray(PSSInst handle) {
		if (handle instanceof PSSArrayInst) {
			List<PSSInst> elems = ((PSSArrayInst) handle).elements();
			return !elems.isEmpty() && elems.get(0) instanceof PSSActionInst;
		}
		return handle instanceof PSSRefInst && ((PSSRefInst) handle).referenceOrNull() instanceof PSSActionInst;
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
