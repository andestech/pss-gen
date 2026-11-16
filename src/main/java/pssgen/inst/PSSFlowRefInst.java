package pssgen.inst;

import java.util.*;

import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;

public class PSSFlowRefInst extends PSSInst {
	private PSSInst m_var;
	private boolean m_output;
	/** "file:line:col: " of the declaration, or "" */
	private String m_where = "";
	/** the declaration as written, or null */
	private String m_text;

	public PSSFlowRefInst(String id, String type, PSSModel type_decl, boolean output) {
		super(id, type, type_decl, false);
		m_var = null;
		m_output = output;
	}
	/**
	 * Makes this reference refer to inst, a flow object, and keeps the record of the
	 * references of the object it referred to before and of inst.
	 *
	 * @param inst the flow object, or null to unbind
	 */
	public void bind(PSSInst inst) {
		if (m_var instanceof PSSStructInst)
			((PSSStructInst) m_var).removeReference(this);
		m_var = inst;
		if (inst instanceof PSSStructInst)
			((PSSStructInst) inst).addReference(this);
	}
	public PSSModel getTypeModel() {
		return getTypeDecl();
	}

	/**
	 * Records the declaration of this reference.
	 *
	 * @param where "file:line:col: " of the declaration, or ""
	 * @param text  the declaration as written, or null
	 */
	public void setSource(String where, String text) {
		m_where = where;
		m_text = text;
	}

	/** @return "file:line:col: " of the declaration of this reference, or "" */
	public String getDeclWhere() {
		return m_where;
	}

	/** @return the declaration of this reference as written, or null */
	public String getDeclText() {
		return m_text;
	}
	public boolean isOutput() {
		return m_output;
	}

	@Override
	public PSSInst findInstanceUnder(String hierarchy_id) {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		return m_var.findInstanceUnder(hierarchy_id);
	}

	@Override
	public PSSInst findInstance(String hierarchy_id, PSSScope.Context context) {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		return m_var.findInstance(hierarchy_id, context);
	}

	@Override
	public String hiddenByTraversal(String id, PSSScope.Context context) {
		return m_var == null ? null : m_var.hiddenByTraversal(id, context);
	}

	public boolean isBound() {
		return m_var != null;
	}

	public void randomize() {
		if (m_var == null) {
			PSSMessage.Error("REF", "'" + getHierarchyId() + "' is not bound");
		}
		m_var.randomize();
	}

	public void dump(String indent) {
		if (m_var != null) {
			m_var.dump(indent);
		}
		else {
			System.out.println(indent + getId() + " <" + getType() + ">");
		}
	}

	public final PSSInst getVar() {
		return m_var;
	}
}
