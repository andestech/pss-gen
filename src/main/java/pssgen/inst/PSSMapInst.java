package pssgen.inst;

import java.util.List;
import java.util.Map;
import java.util.HashMap;

import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSSetModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSMapVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A {PSSMapInst} is an instance of {@link PSSMapModel}.
 */
public class PSSMapInst extends PSSInst implements PSSIAggregate {

    /** A map for keys */
    Map<PSSVal, PSSInst> m_keys = new HashMap<PSSVal, PSSInst>();

    /** A map for values */
    Map<PSSVal, PSSInst> m_values = new HashMap<PSSVal, PSSInst>();

    /** set by holdValuesAsGiven(): the keys and values hold the values they are given */
    private boolean m_as_given;

    NativeMethod m_method_size = new NativeMethod("size", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return size();
        }
    };

    NativeMethod m_method_clear = new NativeMethod("clear", 0, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            clear();
            return null;
        }
    };

    NativeMethod m_method_delete = new NativeMethod("delete", 1, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            return delete(args.get(0));
        }
    };

    NativeMethod m_method_insert = new NativeMethod("insert", 2, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            insert(args.get(0), args.get(1));
            return null;
        }
    };

    NativeMethod m_method_keys = new NativeMethod("keys", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return keys();
        }
    };

    NativeMethod m_method_values = new NativeMethod("values", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return values();
        }
    };

    /**
     * Constructs an instance of map.
     *
     * @param id       the name of the map
     * @param key_type the key type
     * @param val_type the value type
     */
    public PSSMapInst(String id, PSSMapModel map_type) {
        super(id, "map<" + map_type.getKeyType().getId() + ", " + map_type.getValueType().getId() + ">", map_type, false);

        /* register native methods */
        addNativeMethod(m_method_size);
        addNativeMethod(m_method_clear);
        addNativeMethod(m_method_delete);
        addNativeMethod(m_method_insert);
        addNativeMethod(m_method_keys);
        addNativeMethod(m_method_values);
    }

    @Override
    public PSSMapModel getTypeModel() {
        return (PSSMapModel) super.getTypeModel();
    }

    /**
     * Returns the key type of this map.
     *
     * @return the key type of this map
     */
    public PSSModel getKeyTypeModel() {
        PSSMapModel m = getTypeModel();
        return m == null ? null : m.getKeyType();
    }

    /**
     * Returns the value type of this map.
     *
     * @return the value type of this map
     */
    public PSSModel getValueTypeModel() {
        PSSMapModel m = getTypeModel();
        return m == null ? null : m.getValueType();
    }

    @Override
    public void assign(PSSVal val) {
        m_keys.clear();
        m_values.clear();

        // PSS 3.1 Section 20.3.2
        // Parameters of aggregate data types are passed as a handle.
        // Assigning a reference to an aggregate variable is possible in a function.
        val = PSSRefVal.deref(val);

        if (val instanceof PSSListVal) {
            PSSListVal v = (PSSListVal) val;
            if (!v.isEmpty()) {
                PSSMessage.Error("PSSMapInst", "Cannot assign a map a non-empty list value.");
            }
        } else if (val instanceof PSSMapVal) {
            PSSMapVal m = (PSSMapVal) val;
            // The entries themselves: the empty literal {} has no key type to build keys() from.
            // In their order, so that of two keys that are one key in the key type the value
            // given last is kept.
            for (Map.Entry<PSSVal, PSSVal> e : m.entriesInOrder())
                insert(e.getKey(), e.getValue());
        } else
            PSSMessage.Error("PSSMapInst", "A map can only be assigned a map_literal.");
    }

    @Override
    public PSSInst indexOf(PSSVal key) {
        PSSMapModel map_type = getTypeModel();

        if (!map_type.getKeyType().isCompatible(key.getTypeModel()))
            PSSMessage.Error("", "The key type " + key.getTypeModel().getText() + " of " + key.getText()
                    + " is incompatible with map " + getId());

        key = keyOf(key);
        PSSInst vi = m_values.get(key);
        if (vi == null)
            vi = newEntry(key);

        return vi;
    }

    /**
     * Creates the key instance and the value instance of a key this map does not hold yet.
     *
     * @param key the key as this map holds it
     * @return the value instance, holding no value yet
     */
    private PSSInst newEntry(PSSVal key) {
        PSSMapModel map_type = getTypeModel();
        PSSInst ki = map_type.getKeyType().declInst("", false);
        ki.setOwner(this);
        PSSInst vi = map_type.getValueType().declInst("", false);
        vi.setOwner(this);
        if (m_as_given) {
            ki.holdValuesAsGiven();
            vi.holdValuesAsGiven();
        }
        ki.assign(key);
        m_keys.put(key, ki);
        m_values.put(key, vi);
        return vi;
    }

    @Override
    public void holdValuesAsGiven() {
        m_as_given = true;
        for (PSSInst k : m_keys.values())
            k.holdValuesAsGiven();
        for (PSSInst v : m_values.values())
            v.holdValuesAsGiven();
    }

    /**
     * The key as this map holds it. An integer key is the value it takes in the key type
     * (PSS 3.1 Section 8.7.2), the value its key instance stores, so 0x1F and 15 are one key
     * of a map whose key type is bit[4].
     */
    private PSSVal keyOf(PSSVal key) {
        PSSModel kt = getTypeModel().getKeyType();
        if (m_as_given || !(kt instanceof PSSIntModel) || !(key instanceof PSSIntVal))
            return key;
        PSSIntModel m = (PSSIntModel) kt;
        return new PSSIntVal(PSSIntInst.convert(key.toBigInteger(), m.getSize(), m.isSigned()), m);
    }

    /**
     * Tells whether this map holds a key.
     *
     * @param key a key
     * @return true if the map has an element for the key
     */
    public boolean holds(PSSVal key) {
        return m_values.containsKey(keyOf(key));
    }

    /**
     * Tells whether a key of the key type of this map is one the map does not hold. A
     * key of another type is not: indexOf reports it.
     *
     * @param key a key
     * @return true if the key has the key type and the map has no element for it
     */
    public boolean lacks(PSSVal key) {
        PSSMapModel map_type = getTypeModel();
        return map_type.getKeyType().isCompatible(key.getTypeModel()) && !holds(key);
    }

    /**
     * Returns the size of this map instance.
     *
     * @return the size of this map instance
     */
    public PSSIntInst size() {
        PSSVal sv = new PSSIntVal(m_keys.size());
        // PSS 3.1 Section 7.9: the result type is int
        PSSIntInst si = new PSSIntInst("", false, PSSIntModel.DEFAULT_INT_SIZE, true);
        si.setReadOnly(true);
        si.assign(sv);
        return si;
    }

    /**
     * Clears this map.
     */
    public void clear() {
        m_keys.clear();
        m_values.clear();
    }

    /**
     * Removes the value associated with the specified key and returns the value.
     *
     * @param key a key
     * @return the value associated with the key before being removed
     */
    public PSSInst delete(PSSVal key) {
        PSSMapModel map_type = getTypeModel();

        if (!map_type.getKeyType().isCompatible(key.getTypeModel()))
            PSSMessage.Error("", "The key type " + key.getTypeModel().getText() + " of " + key.getText()
                    + " is incompatible with map " + getId());

        PSSVal held = keyOf(key);
        m_keys.remove(held);
        PSSInst vi = m_values.remove(held);
        if (vi == null)
            PSSMessage.Fatal("Accessing a non-existing key " + key.getText() + " of map " + getId());
        return vi;
    }

    /**
     * Inserts a key-value pair to this map.
     *
     * @param k a key
     * @param v a value
     */
    public void insert(PSSVal k, PSSVal v) {
        PSSMapModel map_type = getTypeModel();

        if (!map_type.getKeyType().isCompatible(PSSRefVal.typeOf(k)))
            PSSMessage.Error("", "The key type " + PSSRefVal.typeOf(k).getText() + " of " + k.getText()
                    + " is incompatible with map " + getId());
        // PSS 3.1 Section 4.8.1: the empty literal {} has no type of its own; it is the
        // empty value of a collection value type, and the assignment below checks it.
        PSSModel vt = PSSRefVal.typeOf(v);
        // PSS 3.1 Section 4.8.2: a value list literal is the value of an array, a list or a
        // set; for a map of sets it is a set of the literal's elements.
        if (v instanceof PSSListVal && ((PSSListVal) v).isLiteral() && vt != null
                && map_type.getValueType() instanceof PSSSetModel)
            vt = new PSSSetModel(((PSSListModel) vt).getElementTypeModel());
        if (vt == null ? !(map_type.getValueType() instanceof PSSIAggregate)
                : !map_type.getValueType().isCompatible(vt))
            PSSMessage.Error("", "The value type " + (vt == null ? "{}" : vt.getText()) + " of " + v.getText()
                    + " is incompatible with map " + getId());

        k = keyOf(k);
        PSSInst vi = m_values.get(k);
        if (vi == null)
            vi = newEntry(k);
        vi.assign(v);
    }

    /**
     * Returns the key set.
     *
     * @return the key set
     */
    public PSSSetInst keys() {
        PSSMapModel map_type = getTypeModel();

        PSSSetInst res = PSSSetInst.ofElementDataType("", map_type.getKeyType());
        if (m_as_given)
            res.holdValuesAsGiven();
        for (PSSInst k : m_keys.values()) {
            if (k instanceof PSSIScalarInst)
                res.insert(k.toVal());
            else
                res.insert(k);
        }
        return res;
    }

    /**
     * Returns the value list
     *
     * @return the value list
     */
    public PSSListInst values() {
        PSSMapModel map_type = getTypeModel();

        PSSListInst res = PSSListInst.ofElementDataType("", map_type.getValueType());
        if (m_as_given)
            res.holdValuesAsGiven();
        for (PSSInst v : m_values.values()) {
            if (v instanceof PSSIScalarInst)
                res.pushBack(v.toVal());
            else
                res.pushBack(v);
        }
        return res;
    }

    @Override
    public PSSMapVal toVal() {
        PSSMapVal res = new PSSMapVal(getTypeModel());
        for (PSSVal k : m_keys.keySet()) {
            res.insert(m_keys.get(k).toVal(), m_values.get(k).toVal());
        }
        return res;
    }

    public void randomize() {
        // PSS V3.1 - 7.1 General
        // The map collection type is not randomizable.
    }

    @Override
    public PSSVal emptyCollectionVal() {
        return new PSSMapVal(null);
    }

    @Override
    public boolean holdsValuesAsGiven() {
        return m_as_given;
    }
}
