package pssgen.inst;

/**
 * An enum item, a static constant member of the enumeration type that declares it (PSS
 * 3.1 Section 7.5.1). It holds the item's integer value; its id is the item's name, which
 * a target template prints for a reference to the item (PSS 3.1 Section 4.7.1.1).
 */
public class PSSEnumItemInst extends PSSIntInst {

	/**
	 * Constructs an enum item.
	 *
	 * @param id    the item's name
	 * @param width the width of its value
	 */
	public PSSEnumItemInst(String id, int width) {
		super(id, false, width, true);
		// The item holds the value it is declared with (see PSSEnumModel.fieldWidth).
		holdValuesAsGiven();
	}
}
