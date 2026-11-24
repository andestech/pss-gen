package pssgen.model;

import java.util.*;

import pssgen.inst.PSSInst;

public class PSSComponentDataDeclModel extends PSSModel {

	boolean m_static;
	boolean m_const;

	/** true when the fields are declared mutable (PSS 3.1 Section 9.1.6) */
	boolean m_mutable;

	PSSDataDeclModel m_data_decl;

	/**
	 * Constructs a component data declaration.
	 *
	 * @param data_decl the fields and their type
	 * @param mutable   true for the qualifier mutable
	 */
	public PSSComponentDataDeclModel(PSSDataDeclModel data_decl, boolean mutable) {
		super("");
		m_data_decl = data_decl;
		m_static = false;
		m_const = false;
		m_mutable = mutable;
	}

	public void declInst(PSSInst parent_inst) {
		m_data_decl.evalComponentData(parent_inst, m_mutable);
	}
	public void dump(String indent) {
		m_data_decl.dump(indent);
	}
}

