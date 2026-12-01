package pssgen.inst;

import java.math.BigInteger;
import java.util.List;
import java.util.ArrayList;

import pssgen.expr.PSSPrimaryExpression;
import pssgen.model.PSSArrayModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSArrayInst} is an instance of an array.
 */
public class PSSArrayInst extends PSSInst implements PSSIAggregate {

    /** the data type of array elements */
    PSSModel m_elem_type_model;

    /** the declared dimension of this array */
    int m_dim = 0;

    /** the array elements */
    List<PSSInst> m_array = new ArrayList<PSSInst>();

    /** set by holdValuesAsGiven(): the elements hold the values they are given */
    private boolean m_as_given;

    NativeMethod m_method_size = new NativeMethod("size", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return size();
        }
    };

    NativeMethod m_method_sum = new NativeMethod("sum", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return sum();
        }
    };

    NativeMethod m_method_to_list = new NativeMethod("to_list", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return toList();
        }
    };

    NativeMethod m_method_to_set = new NativeMethod("to_set", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return toSet();
        }
    };

    /**
     * Constructs this array instance
     *
     * @param id         the name of this array
     * @param type_model the data type of this array
     * @param rand       {@code true} if this array can be randomized
     */
    public PSSArrayInst(String id, PSSArrayModel type_model, boolean rand) {
        super(id, type_model.getId(), type_model, rand);

        m_elem_type_model = type_model.getElementTypeModel();
        m_dim = type_model.getArraySize();

        // PSS 3.1 Section 7.9.2: an array with N elements has the indexes 0 to N-1; a size
        // below 1 gives no element to index.
        if (m_dim <= 0)
            PSSMessage.Error("PSS 3.1 Section 7.9.2", "The array '" + id + "' is declared with the size " + m_dim
                    + ", which gives it no element");

        for (int i = 0; i < m_dim; i++) {
            PSSInst inst = m_elem_type_model.declInst(id + "[" + i + "]", isRand());
            inst.setOwner(this);
            m_array.add(inst);
        }

        addNativeMethod(m_method_size);
        addNativeMethod(m_method_sum);
        addNativeMethod(m_method_to_list);
        addNativeMethod(m_method_to_set);
    }

    /**
     * Returns an array with elements of a specified type and a specified array
     * size.
     *
     * @param id         the name of this array
     * @param type_model the data type of array elements
     * @param dim        the array dimension
     * @param rand       {@code true} if this array can be randomized
     */
    public static PSSArrayInst ofElementDataType(String id, PSSModel type_model, int dim, boolean rand) {
        return new PSSArrayInst(id, new PSSArrayModel(type_model, new PSSPrimaryExpression(new PSSIntVal(dim))), rand);
    }

    @Override
    public PSSArrayModel getTypeModel() {
        return (PSSArrayModel) super.getTypeModel();
    }

    /**
     * Returns the data type of array elements.
     *
     * @return the data type of array elements
     */
    public PSSModel getElementTypeModel() {
        return m_elem_type_model;
    }

    @Override
    public void assign(PSSVal val) {
        // PSS 3.1 Section 20.3.2
        // Parameters of aggregate data types are passed as a handle.
        // Assigning a reference to an aggregate variable is possible in a function.
        val = PSSRefVal.deref(val);

        if (!(val instanceof PSSListVal))
            PSSMessage.Fatal("The array type should be assigned as a PSSArrayVal.");

        PSSListVal arrayVal = (PSSListVal) val;

        // The empty literal {} has no element type; the size check below rejects it.
        if (arrayVal.getElementTypeModel() != null
                && !m_elem_type_model.isCompatible(arrayVal.getElementTypeModel()))
            PSSMessage.Error("ArrayInst", "The element type " +
                    arrayVal.getTypeModel().getText() + " of " +
                    arrayVal.getText() + " is incompatible with array " + getId());

        // PSS 3.1 Sections 4.8.2 and 8.3: a value list literal, or an array, assigned to an
        // array has as many elements as the array.
        if (arrayVal.size() != m_dim)
            PSSMessage.Error(arrayVal.isLiteral() ? "PSS 3.1 Section 4.8.2" : "PSS 3.1 Section 8.3",
                    (arrayVal.isLiteral() ? "The value " : arrayVal.isArray() ? "The array value " : "The list value ")
                            + arrayVal.getText() + " assigned to '" + getId() + "' has " + arrayVal.size()
                            + " elements; a value of type " + getTypeModel().getText() + " has " + m_dim);

        for (int i = 0; i < m_dim; i++) {
            PSSInst elemInst = m_array.get(i);
            PSSVal elemVal = arrayVal.getValList().get(i);
            elemInst.assign(elemVal);
        }
    }

    @Override
    public void holdValuesAsGiven() {
        m_as_given = true;
        for (PSSInst e : m_array)
            e.holdValuesAsGiven();
    }

    @Override
    public void randomize() {
        if (isRand()) {
            for (PSSInst elem : m_array)
                elem.randomize();
        }
    }

    @Override
    public PSSInst indexOf(PSSVal index) {
        if (!(index instanceof PSSIntVal))
            PSSMessage.Error("ArrayInst",
                    "The index of an array must be a PSSIntVal.");

        int idx = index.toInt();
        if (idx < 0 || idx >= m_dim)
            PSSMessage.Error("ArrayInst", "'" + getHierarchyId() + "'" +
                    "index '" + idx + "' is out of range.");
        return m_array.get(idx);
    }

    /**
     * Returns the declared number of elements of this array.
     *
     * @return the number of elements
     */
    public int getDim() {
        return m_dim;
    }

    /**
     * Returns the size of this array.
     *
     * @return the size of this array
     */
    public PSSIntInst size() {
        // PSS 3.1 Section 7.9: the result type is int
        PSSIntInst res = new PSSIntInst("", false, PSSIntModel.DEFAULT_INT_SIZE, true);
        res.setReadOnly(true);
        res.assign(new PSSIntVal(m_dim));
        return res;
    }

    /**
     * Returns the summation of the elements in this array.
     *
     * @return the summation of the array elements
     */
    public PSSIntInst sum() {
        if (!(m_elem_type_model instanceof PSSIntModel))
            PSSMessage.Error("ArrayInst",
                    "Array.sum() is only used on `int` or `bit` type.");

        // the elements are added as integers of unlimited size; the store into the int
        // result converts the sum
        BigInteger sum = BigInteger.ZERO;
        for (PSSVal e : toVal().getValList())
            sum = sum.add(e.toBigInteger());

        // PSS 3.1 Section 7.9: the result type is int
        PSSIntInst res = new PSSIntInst("", false, PSSIntModel.DEFAULT_INT_SIZE, true);
        res.setReadOnly(true);
        res.assign(new PSSIntVal(sum));

        return res;
    }

    /**
     * Converts this array to a set.
     *
     * @return the set view of this array
     */
    public PSSSetInst toSet() {
        PSSSetInst set = PSSSetInst.ofElementDataType("", m_elem_type_model);
        if (m_as_given)
            set.holdValuesAsGiven();
        for (PSSInst e : m_array) {
            if (e instanceof PSSIScalarInst)
                set.insert(e.toVal());
            else
                set.insert(e);
        }
        return set;
    }

    /**
     * Converts this array to a list.
     *
     * @return the list view of this array
     */
    public PSSListInst toList() {
        PSSListInst res = PSSListInst.ofElementDataType("", m_elem_type_model);
        if (m_as_given)
            res.holdValuesAsGiven();
        for (PSSInst e : m_array) {
            if (e instanceof PSSIScalarInst)
                res.pushBack(e.toVal());
            else
                res.pushBack(e);
        }
        return res;
    }

    @Override
    public PSSListVal toVal() {
        PSSListVal res = PSSListVal.ofArray(m_elem_type_model);
        for (PSSInst elem : m_array)
            res.add(elem.toVal());
        return res;
    }

    /**
     * Returns the elements of this array.
     *
     * @return the elements of this array, in index order
     */
    public List<PSSInst> elements() {
        return java.util.Collections.unmodifiableList(m_array);
    }

    @Override
    void rename(String id) {
        super.rename(id);
        for (int i = 0; i < m_array.size(); i++)
            m_array.get(i).rename(id + "[" + i + "]");
    }

    @Override
    public boolean holdsValuesAsGiven() {
        return m_as_given;
    }
};
