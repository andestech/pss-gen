package pssgen.model;

import java.util.*;

import pssgen.inst.PSSInst;

public class PSSAttrField extends PSSModel {

	private boolean m_rand;

	PSSDataDeclModel m_data_decl;

	public PSSAttrField(boolean rand, PSSDataDeclModel data_decl) {
		super("");
		m_rand = rand;
		m_data_decl = data_decl;
	}

	@Override
	public boolean isCompatible(PSSModel model) {
		if (model instanceof PSSAttrField) {
			PSSAttrField m = (PSSAttrField) model;
			return m_data_decl.isCompatible(m.m_data_decl);
		}
		return false;
	}

	public void eval(PSSInst parent_inst) {
		m_data_decl.eval(parent_inst, m_rand);
	}

	/** The instance of the field id as eval makes it, or null (see PSSDataDeclModel.newFieldInst). */
	PSSInst newFieldInst(PSSInst parent_inst, String id) {
		return m_data_decl.newFieldInst(parent_inst, id, m_rand);
	}

	public String getText() {
		String result = "";
		if (m_rand) {
			result = result.concat("rand ");
		}
		result = result + m_data_decl.getText();
		return result;
	}

	public void dump (String indent) {
		System.out.println(indent + getText());
	}

	public final boolean isRand() {
		return m_rand;
	}
}
