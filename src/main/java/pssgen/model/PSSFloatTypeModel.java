package pssgen.model;

import pssgen.inst.PSSInst;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

/**
 * A {@code PSSFloatTypeModel} is a floating-point type (PSS 3.0 Section 7.3), which
 * PSSGen does not implement. A field of this type may be declared; resolving the type
 * or creating an instance of it raises the PSS-ERROR, so that sources which declare
 * such a field in a type that is never instantiated, or a collection of it that never
 * holds an element, keep working.
 */
public class PSSFloatTypeModel extends PSSDataTypeModel {

	/** the message of the PSS-ERROR, with the location of the type in the source */
	private final String m_unsupported;

	/**
	 * Constructs this data type.
	 *
	 * @param loc         a model where this data type appears, not necessarily the parent
	 * @param type        the keyword that names this data type
	 * @param unsupported the message of the PSS-ERROR raised on its first use
	 */
	public PSSFloatTypeModel(PSSModel loc, String type, String unsupported) {
		super(loc, type);
		m_unsupported = unsupported;
	}

	@Override
	public PSSModel resolve() {
		PSSMessage.Error("UNSUPPORTED", m_unsupported);
		return null;
	}

	@Override
	public PSSInst declInst(String id, boolean rand, PSSRun run) {
		PSSMessage.Error("UNSUPPORTED", m_unsupported);
		return null;
	}
}
