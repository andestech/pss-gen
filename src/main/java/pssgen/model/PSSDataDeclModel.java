package pssgen.model;

import java.util.*;

import pssgen.expr.PSSExpected;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStaticConstInst;

public class PSSDataDeclModel extends PSSModel {

	private PSSModel m_type;
	PSSDataInstListModel m_inst_list;

	/** the static constants of the fields, in the order of m_inst_list; null for other fields */
	private List<PSSStaticConstInst> m_static;

	public PSSDataDeclModel(PSSModel type) {
		super("");
		m_type = type;
		m_inst_list = new PSSDataInstListModel();
	}

	@Override
	public boolean isCompatible(PSSModel model) {
		if (model instanceof PSSDataDeclModel) {
			PSSDataDeclModel m = (PSSDataDeclModel) model;
			return m_type.isCompatible(m.m_type);
		}
		return false;
	}

	public void addDataInst(PSSDataInstModel data_inst) {
		m_inst_list.add(data_inst);
		// PSS 3.1 Section 8.4.3: the initializer is the source of an assignment to the
		// declared type.
		PSSExpected.attach(data_inst.getInitExp(), scope -> fieldType(data_inst.getId()));
	}

	/** the names of the fields this declaration declares, in order */
	public List<String> ids() {
		List<String> ids = new ArrayList<String>();
		for (int i=0; i<m_inst_list.size(); i++)
			ids.add(m_inst_list.get(i).getId());
		return ids;
	}

	/** true if this declaration declares a field of this name */
	boolean declares(String id) {
		for (int i=0; i<m_inst_list.size(); i++) {
			if (m_inst_list.get(i).getId().equals(id))
				return true;
		}
		return false;
	}

	/**
	 * The declared type of the field of this name, as written; an array type for a field
	 * declared with dimensions. Nothing is evaluated.
	 *
	 * @return the type, or null when this declaration declares no field of this name
	 */
	@Override
	public PSSModel fieldType(String id) {
		for (int i=0; i<m_inst_list.size(); i++) {
			PSSDataInstModel d_inst = m_inst_list.get(i);
			if (d_inst.getId().equals(id))
				return d_inst.getDimExp() == null ? m_type : new PSSArrayModel(m_type, d_inst.getDimExp());
		}
		return null;
	}

	public void eval(PSSInst parent_inst, boolean rand) {
		eval(parent_inst, rand, false, false);
	}

	/**
	 * The instance of the field id as eval makes it, without its initial value and not
	 * added to parent_inst.
	 *
	 * @return the instance, or null when this declaration declares no such field, declares
	 *         it with dimensions, or declares static constants
	 */
	PSSInst newFieldInst(PSSInst parent_inst, String id, boolean rand) {
		if (m_static != null)
			return null;
		for (int i=0; i<m_inst_list.size(); i++) {
			PSSDataInstModel d_inst = m_inst_list.get(i);
			if (d_inst.getId().equals(id))
				return d_inst.getDimExp() == null ? d_inst.newInst(parent_inst, m_type, rand) : null;
		}
		return null;
	}

	/**
	 * Adds the fields of this component data declaration to the component parent_inst.
	 *
	 * @param parent_inst the component instance
	 * @param mutable     true for fields declared mutable (PSS 3.1 Section 9.1.6),
	 *                    which a static constant never is
	 */
	public void evalComponentData(PSSInst parent_inst, boolean mutable) {
		eval(parent_inst, false, true, mutable);
	}

	/**
	 * Adds the fields of this declaration to parent_inst.
	 *
	 * @param parent_inst the instance that holds the fields
	 * @param rand        true for random fields
	 * @param component   true for component data fields (PSS 3.1 Section 9.1.4.1 e))
	 * @param mutable     true for component data fields declared mutable
	 */
	private void eval(PSSInst parent_inst, boolean rand, boolean component, boolean mutable) {
		for (int i=0; i<m_inst_list.size(); i++) {
			PSSDataInstModel d_inst = m_inst_list.get(i);
			if (m_static == null) {
				PSSInst inst = d_inst.eval(parent_inst, m_type, rand);
				if (component)
					inst.setComponentField(mutable);
				continue;
			}
			// The field of an instance that stands for a static constant has the
			// constant's value, which is evaluated once, without the instance.
			PSSInst inst = d_inst.newInst(parent_inst, m_type, rand);
			parent_inst.addInst(inst);
			PSSInst value = m_static.get(i).resolveStatic(parent_inst.runOrNull());
			if (value != null && d_inst.getInitExp() != null)
				inst.assign(value.toVal());
			inst.setReadOnly(true);
			inst.setConstOf(m_static.get(i).constName());
		}
	}

	/**
	 * Declares the fields of this declaration as static constants of a type or package
	 * (PSS 3.1 Sections 7.1.1, 18.1.1.1 b)), found by name through the static members of
	 * scope.
	 *
	 * @param scope the type or package that declares the constants
	 * @param lex   the lexical scope the declaration is written in
	 */
	public void declStatic(PSSModel scope, PSSLexicalScope lex) {
		m_static = new ArrayList<PSSStaticConstInst>();
		for (int i=0; i<m_inst_list.size(); i++) {
			PSSStaticConstInst c = new PSSStaticConstInst(scope, m_inst_list.get(i), m_type, lex);
			m_static.add(c);
			scope.addStaticInst(c);
		}
	}

	public String getText() {
		String result = m_type.getText() + " " + m_inst_list.getText();;
		return result;
	}

	public void dump (String indent) {
		System.out.println(indent + getText());
	}

	public final PSSModel getType() {
		return m_type;
	}
}
