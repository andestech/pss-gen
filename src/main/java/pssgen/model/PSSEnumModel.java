package pssgen.model;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Supplier;

import pssgen.inst.PSSEnumInst;
import pssgen.inst.PSSEnumItemInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSEnumModel extends PSSModel {

	/** PSS 3.1 Section 7.5: each item has the integer value of its constant expression */
	private LinkedHashMap<String, BigInteger> m_items;

	private BigInteger m_default_val;

	/** true once the items are declared as static instances of this model */
	private transient boolean m_items_declared;

	public PSSEnumModel(String id) {
		super(id);
		m_items = new LinkedHashMap<String, BigInteger>();
		m_default_val = BigInteger.ZERO;
	}

	/**
	 * Returns items in this enum.
	 *
	 * @return items in this enum.
	 */
	public String[] getEnumItems() {
		return m_items.keySet().toArray(new String[0]);
	}

	/**
	 * Returns the value of a specified item in this enum.
	 *
	 * @param item an item in this enum
	 * @return the value of item in this enum
	 */
	public BigInteger getEnumItemValue(String item) {
		resolveItems();
		return m_items.get(item);
	}

	/**
	 * Returns {@code true} if this enum has an item of a specified name.
	 *
	 * @param item an item name
	 * @return {@code true} if this enum has the item
	 */
	public boolean hasEnumItem(String item) {
		return m_items.containsKey(item);
	}

	/** where each item is declared, as "file:line:col: " (see PSSRun.sourceOrder) */
	private final Map<String, String> m_item_where = new LinkedHashMap<String, String>();

	/**
	 * Records where an item is declared.
	 *
	 * @param item  the item
	 * @param where its location as "file:line:col: "
	 */
	public void setItemWhere(String item, String where) {
		m_item_where.put(item, where);
	}

	/**
	 * Returns the item named item as the static constant of this type that a name whose
	 * expected type is this type references (PSS 3.1 Section 18.3 a)).
	 *
	 * @param item an item name
	 * @param run  the run the reference is evaluated in, or null
	 * @return the item, or null when this type has none of that name
	 */
	public PSSInst itemInst(String item, PSSRun run) {
		if (!hasEnumItem(item))
			return null;
		declEnumItem(null);
		return findOwnConst(item, run);
	}

	/** the names of the items of every enum type, which a name must be to name an item */
	private static final Set<String> s_item_names = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/**
	 * Tells whether some enum type has an item of this name: a quick test before a name is
	 * looked up among the items of its expected type.
	 *
	 * @param name a name
	 * @return false when no enum type has an item of this name
	 */
	public static boolean isItemName(String name) {
		return s_item_names.contains(name);
	}

	/**
	 * PSS 3.1 Section 18.2 c): an enum item is referenced in the initializer of a constant
	 * only after its declaration. A declaration order holds only within a file (see
	 * PSSRun.sameSource), so an item of another file is never reported.
	 *
	 * @param item the item referenced
	 * @param run  the run the reference is evaluated in, or null
	 */
	public void checkReferenced(String item, PSSRun run) {
		if (run == null || !run.inConstInitializer())
			return;
		String at = m_item_where.get(item);
		long own = run.sourceOrder(at);
		long outer = run.constOrder();
		if (PSSRun.sameSource(own, outer) && own > outer) {
			PSSMessage.ErrorInConst("PSS 3.1 Section 18.2 c)", "An enum item is referenced in the initializer of "
				+ "a constant only after its declaration: '" + run.constText() + "' references "
				+ getHierarchyId() + "::" + item + ", declared later at " + at.substring(0, at.length() - 2));
		}
	}

	public void addEnumItem(String id) {
		s_item_names.add(id);
		if (m_pending != null) {
			addEnumItem(id, (Supplier<PSSVal>) null);
			return;
		}
		m_items.put(id, m_default_val);
		m_default_val = m_default_val.add(BigInteger.ONE);
	}

	public void addEnumItem(String id, PSSVal val) {
		s_item_names.add(id);
		if (m_pending != null) {
			addEnumItem(id, () -> val);
			return;
		}
		m_default_val = val.toBigInteger();
		m_items.put(id, m_default_val);
		m_default_val = m_default_val.add(BigInteger.ONE);
	}

	/**
	 * The items from the first whose value names a declaration, in order, each with the
	 * evaluation of its value or null for an item without one; null when every item has
	 * its value. An item without a value is the one before it plus 1, so every item after
	 * such an item waits for it.
	 */
	private transient LinkedHashMap<String, Supplier<PSSVal>> m_pending;

	/**
	 * Adds an item whose value is evaluated by resolveItems, once every declaration of the
	 * model is known: the value may name a constant declared after the enum.
	 *
	 * @param id    the item
	 * @param value the evaluation of its value, or null for an item without one
	 */
	public void addEnumItem(String id, Supplier<PSSVal> value) {
		s_item_names.add(id);
		if (m_pending == null)
			m_pending = new LinkedHashMap<String, Supplier<PSSVal>>();
		m_pending.put(id, value);
		m_items.put(id, null);
	}

	/** true while resolveItems evaluates the values of m_pending */
	private transient boolean m_resolving;

	/**
	 * Evaluates the values of the items added with a Supplier, in order. Every read of an
	 * item value calls it first, so a value that reads a constant of another enum type
	 * finds that type's items evaluated; a value that reads its own enum type has none.
	 */
	public void resolveItems() {
		if (m_pending == null)
			return;
		if (m_resolving)
			PSSMessage.Error("PSS 3.1 Section 7.5.1", "The value of an item of '" + getId() + "' cannot depend on '" + getId() + "' itself");
		m_resolving = true;
		try {
			m_pending.forEach((id, value) -> {
				if (value != null)
					m_default_val = value.get().toBigInteger();
				m_items.put(id, m_default_val);
				m_default_val = m_default_val.add(BigInteger.ONE);
			});
			m_pending = null;
		} finally {
			m_resolving = false;
		}
	}

	/**
	 * The width of a field of this type: that of {@code int}, 32 bits signed, when every
	 * item fits, else 65 bits, the width of an unsized number. PSS 3.1 Section 7.5.1 c)
	 * limits the item values only when a base type is specified, so PSSGen does not limit
	 * them otherwise: a field and an item hold an item value as given whatever this width.
	 */
	public int fieldWidth() {
		resolveItems();
		BigInteger min = BigInteger.ONE.shiftLeft(PSSIntModel.INT_SIZE - 1).negate();
		BigInteger max = BigInteger.ONE.shiftLeft(PSSIntModel.INT_SIZE - 1).subtract(BigInteger.ONE);
		for (BigInteger v : m_items.values()) {
			if (v.compareTo(min) < 0 || v.compareTo(max) > 0)
				return PSSIntModel.UNSIZED_NUMBER_SIZE;
		}
		return PSSIntModel.INT_SIZE;
	}

	public PSSEnumInst declInst(String id, boolean rand) {
		PSSEnumInst enum_var = new PSSEnumInst(id, getId(), this, rand);
		return enum_var;
	}

	public void declEnumItem(PSSInst inst) {
		// Every component instance declares the enums in scope, but an item is one
		// static constant of its type: a second declaration would only lengthen the
		// list that each static name lookup scans.
		if (m_items_declared)
			return;
		resolveItems();
		m_items_declared = true;
		int width = fieldWidth();
		m_items.forEach((key, v) -> {
			PSSIntInst item = new PSSEnumItemInst(key, width, this);
			PSSIntVal val = new PSSIntVal(v);
			item.assign(val);

			// Enum items can be declared in a package or a component. Enum items are
			// considered static constant members of the enumeration type in which they are
			// declared (PSS 3.1 Section 7.5.1).
			addStaticInst(item);
		});
	}

	@Override
	public void dump(String indent) {

		resolveItems();
		System.out.println(indent + "enum " + getId() + " {");

		m_items.forEach((key, v) -> {
			System.out.println(indent + key + "=" + v);
		});
		System.out.println(indent + "}");
	}

	/**
	 * A value of this type is an item, which is held as its integer value (see
	 * declEnumItem) and carries an integer type, as the value of a field of this type
	 * does. So a value of an integer type is taken as a value of this type; which
	 * enumeration type an item is of is not looked at. A collection of another
	 * enumeration type carries that type and is compared by its items.
	 */
	@Override
	public boolean isCompatible(PSSModel model) {
		resolveItems();
		if (model instanceof PSSDataTypeModel)
			model = ((PSSDataTypeModel) model).resolve();
		if (model instanceof PSSIntModel)
			return true;
		if (model instanceof PSSEnumModel) {
			PSSEnumModel m = (PSSEnumModel) model;
			m.resolveItems();
			if (m_items.size() != m.m_items.size())
				return false;
			for (String str : m_items.keySet()) {
				if (!m.m_items.containsKey(str))
					return false;
				if (m_items.get(str) != m.m_items.get(str))
					return false;
			}
			return true;
		}
		return false;
	}

}
