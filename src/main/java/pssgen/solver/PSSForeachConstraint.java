package pssgen.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import pssgen.expr.PSSExpected;
import pssgen.expr.PSSExpression;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSListInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSICollection;
import pssgen.value.PSSIIterator;
import pssgen.value.PSSVal;

/**
 *
 */
public class PSSForeachConstraint extends PSSConstraint {

    String m_iterator_identifier = null;

    PSSExpression m_expression = null;

    String m_index_identifier = null;

    ArrayList<PSSConstraint> m_constraints = null;

    public PSSForeachConstraint(String iterator, PSSExpression exp, String index, List<PSSConstraint> constraints) {
        m_iterator_identifier = iterator;
        m_expression = exp;
        m_index_identifier = index;
        m_constraints = new ArrayList<PSSConstraint>(constraints);
    }

    @Override
    public boolean callFree() {
        return callFree(m_expression) && callFree(m_constraints);
    }

    @Override
    public PSSDomainMap deduceDomain(PSSInst var) {
        PSSDomainMap res = new PSSDomainMap();

        PSSVal e = m_expression.eval(var);

        if (!(e instanceof PSSICollection))
            PSSMessage.Error("", m_expression.getText() + " is not a collection type");

        PSSICollection c = (PSSICollection) e;
        PSSInst coll = m_expression.fieldInst(var);
        List<PSSInst> elements = randElements(coll);
        PSSIIterator it = c.iterator();
        for (int n = 0; it.hasNext(); n++) {
            PSSNamespaceInst foreach_inst = enter(var, c, e, it.next(), coll, elements, n);

            // The solver draws again after a PSSException.failedDraw, so the iterator
            // scope is left on any exit.
            try {
                for (var constraint : m_constraints) {
                    PSSDomainMap m = constraint.deduceDomain(foreach_inst);
                    if (m != null)
                        res.joinIn(m);
                }
            } finally {
                var.getInsts().remove(foreach_inst);
            }
        }

        return res;
    }

    @Override
    public boolean validate(PSSInst var) {

        m_unmet = null;
        PSSVal e = m_expression.eval(var);

        if (!(e instanceof PSSICollection))
            PSSMessage.Error("", m_expression.getText() + " is not a collection type");

        boolean res = true;
        PSSICollection c = (PSSICollection) e;
        PSSInst coll = m_expression.fieldInst(var);
        List<PSSInst> elements = randElements(coll);
        PSSIIterator it = c.iterator();
        for (int n = 0; it.hasNext(); n++) {
            PSSNamespaceInst foreach_inst = enter(var, c, e, it.next(), coll, elements, n);

            try {
                for (PSSConstraint constraint : m_constraints) {
                    if (!constraint.validate(foreach_inst)) {
                        if (m_unmet == null)
                            m_unmet = constraint.rejecting();
                        res = false;
                        break;
                    }
                }
            } finally {
                var.getInsts().remove(foreach_inst);
            }

        }
        return res;
    }

    @Override
    void probe(PSSInst var) {
        PSSVal e = m_expression.eval(var);
        if (!(e instanceof PSSICollection)) {
            validate(var);
            return;
        }
        PSSICollection c = (PSSICollection) e;
        PSSInst coll = m_expression.fieldInst(var);
        List<PSSInst> elements = randElements(coll);
        PSSIIterator it = c.iterator();
        for (int n = 0; it.hasNext(); n++) {
            PSSNamespaceInst foreach_inst = enter(var, c, e, it.next(), coll, elements, n);
            try {
                PSSIfConstraint.probeAll(m_constraints, foreach_inst);
            } finally {
                var.getInsts().remove(foreach_inst);
            }
        }
    }

    /** the first constraint of the body that the last validate() found not to hold */
    private transient PSSConstraint m_unmet;

    @Override
    PSSConstraint rejecting() {
        return m_unmet != null ? m_unmet : this;
    }

    /**
     * PSS 3.1 Section 13.1.8 c): the iterator of a foreach constraint is an alias of the
     * collection's element. The elements of a rand array or list are the fields the solver
     * draws, so over such a collection, named by a path without a call (indexes allowed),
     * the iterator refers to the element itself and a constraint on it narrows and redraws
     * that element. The elements of a collection without rand are not drawn, and the value
     * of a path with a call is a temporary; there the iterator holds a copy of the value.
     *
     * @return the elements, in index order, or null when the iterator is a copy
     */
    private static List<PSSInst> randElements(PSSInst coll) {
        if (coll instanceof PSSArrayInst && coll.isRand())
            return ((PSSArrayInst) coll).elements();
        if (coll instanceof PSSListInst && coll.isRand())
            return ((PSSListInst) coll).elements();
        return null;
    }

    /**
     * Creates the namespace of one iteration in var, which shadows the names of the
     * enclosing scopes with the index and iterator of the entry.
     *
     * @param coll     the collection instance, or null when the expression names no field
     * @param elements the elements the iterator refers to, or null for a copy
     * @param n        the position of the entry
     */
    private PSSNamespaceInst enter(PSSInst var, PSSICollection c, PSSVal e, Map.Entry<PSSVal, PSSVal> entry,
            PSSInst coll, List<PSSInst> elements, int n) {
        PSSVal key = entry.getKey();
        PSSVal val = entry.getValue();

        // checked before the namespace is added, which the caller removes only once it has it
        if (m_index_identifier != null) {
            if (!c.isIndexable())
                PSSMessage.Error("", e.getText() + " is not indexable.");
            if (key == null)
                PSSMessage.Error("", "Expression " + m_expression.getText() + " does not have index variables");
        }

        PSSNamespaceInst foreach_inst = new PSSNamespaceInst("");
        foreach_inst.setIterated(coll);
        // PSS 3.1 Section 8.4.3: an index, or an iterator that is no alias of an element,
        // holds an enum value as given and gives its enum type to another operand.
        if (m_index_identifier != null || (m_iterator_identifier != null && elements == null)) {
            PSSModel coll_type = coll != null && !(coll instanceof PSSRefInst) ? coll.getTypeModel()
                    : PSSExpected.collectionType(m_expression, var);
            if (m_index_identifier != null)
                foreach_inst.setEnumVariable(m_index_identifier, PSSExpected.indexEnum(coll_type));
            if (m_iterator_identifier != null && elements == null)
                foreach_inst.setEnumVariable(m_iterator_identifier, PSSExpected.iteratorEnum(coll_type));
        }
        var.addInst(foreach_inst);

        if (m_index_identifier != null) {
            key.getTypeModel().declInst(foreach_inst, m_index_identifier, false);
            PSSInst key_inst = foreach_inst.findInstance(m_index_identifier, PSSScope.Context.ITERATOR);
            key_inst.setReadOnly(true);
            key_inst.holdValuesAsGiven();
            key_inst.assign(key);
        }
        if (m_iterator_identifier != null) {
            if (elements != null) {
                PSSModel elem_type = coll instanceof PSSArrayInst ? ((PSSArrayInst) coll).getElementTypeModel()
                        : ((PSSListInst) coll).getElementTypeModel();
                PSSRefInst alias = new PSSRefModel(elem_type).declInst(m_iterator_identifier, false);
                alias.setReference(elements.get(n));
                foreach_inst.addInst(alias);
            } else {
                val.getTypeModel().declInst(foreach_inst, m_iterator_identifier, false);
                PSSInst val_inst = foreach_inst.findInstance(m_iterator_identifier, PSSScope.Context.ITERATOR);
                val_inst.setReadOnly(true);
                val_inst.holdValuesAsGiven();
                val_inst.assign(val);
            }
        }
        return foreach_inst;
    }

    @Override
    public String getText() {
        StringBuilder sb = new StringBuilder("foreach (");
        if (m_iterator_identifier != null && !m_iterator_identifier.equals(""))
            sb.append(m_iterator_identifier).append(" : ");
        sb.append(m_expression.getText());
        if (m_index_identifier != null && !m_index_identifier.equals(""))
            sb.append("[").append(m_index_identifier).append("]");
        sb.append(")");
        return sb.toString();
    }

}
