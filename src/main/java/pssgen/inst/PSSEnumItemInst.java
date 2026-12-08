package pssgen.inst;

import pssgen.model.PSSEnumModel;
import pssgen.util.PSSRun;

/**
 * An enum item, a static constant member of the enumeration type that declares it (PSS
 * 3.1 Section 7.5.1). It holds the item's integer value; its id is the item's name, which
 * a target template prints for a reference to the item (PSS 3.1 Section 4.7.1.1).
 */
public class PSSEnumItemInst extends PSSIntInst {

	/** the enumeration type that declares the item */
	private final PSSEnumModel m_enum;

	/**
	 * Constructs an enum item.
	 *
	 * @param id    the item's name
	 * @param width the width of its value
	 * @param type  the enumeration type that declares it
	 */
	public PSSEnumItemInst(String id, int width, PSSEnumModel type) {
		super(id, false, width, true);
		m_enum = type;
		// The item holds the value it is declared with (see PSSEnumModel.fieldWidth).
		holdValuesAsGiven();
	}

	/** The enumeration type that declares the item. */
	public PSSEnumModel enumType() {
		return m_enum;
	}

	@Override
	public PSSInst resolveStatic(PSSRun run) {
		// A lookup that only types an expression, or only probes a name, references no item.
		if (run != null && !PSSStaticConstInst.unevaluated() && !run.inProbe())
			m_enum.checkReferenced(getId(), run);
		return this;
	}
}
