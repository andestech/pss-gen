package pssgen.proc;

import java.util.Map;

import pssgen.expr.PSSExpected;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSForeachWrite;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSICollection;
import pssgen.value.PSSIIterator;
import pssgen.value.PSSVal;

public class PSSForeachProcStmt extends PSSProcStmt {

    String m_iterator_identifier = null;

    /**
     * An expression that should be of a collection type (array, list, map, or set)
     */
    PSSExpression m_expression = null;

    String m_index_identifier = null;

    PSSProcStmt m_proc_stmt = null;

    public PSSForeachProcStmt(String iterator, PSSExpression exp, String index, PSSProcStmt stmt) {
        super();
        m_iterator_identifier = iterator;
        m_expression = exp;
        m_index_identifier = index;
        m_proc_stmt = stmt;
        m_proc_stmt.setParent(this);
    }

    /**
     * Iterates the collection (see PSSTyped.iterated). The iterator and the index are
     * declared with the integer type of the elements and of the index of the collection
     * (PSS 3.1 Section 20.7.8; see PSSTyped.iteratorType and PSSTyped.indexType), so a
     * store converts to it; without one, with the type of the first value, holding each
     * value as given. Both are read-only, and the collection, when it is a field or a
     * variable, stays unchanged while the body runs (Section 20.7.8.1 g); see
     * PSSForeachWrite).
     */
    @Override
    public void eval(PSSInst inst) {
        PSSVal e = PSSTyped.iterated(m_expression, inst);
        PSSInst coll = m_expression.fieldInst(inst);
        if (coll != null)
            coll.beginForeach(PSSExpression.writtenText(m_expression));
        if (m_iterator_identifier != null)
            PSSForeachWrite.iteratorBegin();
        try {
            evalElements(inst, e);
        } finally {
            if (m_iterator_identifier != null)
                PSSForeachWrite.iteratorEnd();
            if (coll != null)
                coll.endForeach();
        }
    }

    /**
     * Records in foreach_inst the enum types that the iterator and the index give another
     * operand as their expected type (PSS 3.1 Section 8.4.3): they hold the elements and
     * keys as given.
     */
    private void enumVariables(PSSNamespaceInst foreach_inst, PSSInst inst) {
        PSSModel coll_type = m_iterator_identifier == null && m_index_identifier == null ? null
                : PSSExpected.collectionType(m_expression, inst);
        if (m_iterator_identifier != null)
            foreach_inst.setEnumVariable(m_iterator_identifier, PSSExpected.iteratorEnum(coll_type));
        if (m_index_identifier != null)
            foreach_inst.setEnumVariable(m_index_identifier, PSSExpected.indexEnum(coll_type));
    }

    private void evalElements(PSSInst inst, PSSVal e) {
        PSSModel key_type = m_index_identifier == null ? null
                : PSSTyped.indexType(m_expression, inst);
        PSSModel val_type = m_iterator_identifier == null ? null
                : PSSTyped.iteratorType(m_expression, inst);

        if (!(e instanceof PSSICollection))
            PSSMessage.Error("", m_expression.getText() + " is not a collection type");

        PSSICollection c = (PSSICollection) e;
        PSSIIterator it = c.iterator();
        PSSInst key_inst = null;
        PSSInst val_inst = null;
        /* Create a new namespace to shadow the key and value variables */
        PSSNamespaceInst foreach_inst = new PSSNamespaceInst("");
        enumVariables(foreach_inst, inst);
        inst.addInst(foreach_inst);
        try {
        while (it.hasNext()) {
            Map.Entry<PSSVal, PSSVal> entry = it.next();
            PSSVal key = entry.getKey();
            PSSVal val = entry.getValue();

            if (m_index_identifier != null) {
                if (!c.isIndexable())
                    PSSMessage.Error("", e.getText() + " is not indexable.");
                if (key == null)
                    PSSMessage.Error("", "Expression " + m_expression.getText() + " does not have index variables");
                if (key_inst == null) {
                    PSSModel key_model = key_type != null ? key_type : key.getTypeModel();
                    key_model.declInst(foreach_inst, m_index_identifier, false);
                    key_inst = foreach_inst.findInstance(m_index_identifier, PSSScope.Context.ITERATOR);
                    key_inst.setForeachVariable("index");
                    if (key_type == null)
                        key_inst.holdValuesAsGiven();
                }
                key_inst.assign(key);
            }
            if (m_iterator_identifier != null) {
                if (val_inst == null) {
                    PSSModel val_model = val_type != null ? val_type : val.getTypeModel();
                    val_model.declInst(foreach_inst, m_iterator_identifier, false);
                    val_inst = foreach_inst.findInstance(m_iterator_identifier, PSSScope.Context.ITERATOR);
                    val_inst.setForeachVariable("iterator");
                    if (val_type == null)
                        val_inst.holdValuesAsGiven();
                }
                val_inst.assign(val);
            }
            try {
                m_proc_stmt.evalLocated(foreach_inst);
            } catch (PSSContinueException dontcare) {
                // continue
            }
        }
        } catch (PSSBreakException dontcare) {
            // break
        }
    }

    @Override
    public void dump(String indent) {
        System.out.print(indent + "foreach (");
        if (m_iterator_identifier != null && !m_iterator_identifier.equals(""))
            System.out.print(m_iterator_identifier + " : ");
        System.out.print(m_expression.getText());
        if (m_index_identifier != null && !m_index_identifier.equals(""))
            System.out.print("[" + m_index_identifier + "]");
        m_proc_stmt.dump("  " + indent);
    }

}
