package s2sv;

import IR.SparrowParser;
import IR.ParseException;
import IR.syntaxtree.*;
import IR.visitor.GJDepthFirst;
import java.util.*;

public class S2SV {
    public static void main(String[] args) {
        try {
            Program root = new SparrowParser(System.in).Program();
            BuildVisitor bv = new BuildVisitor();
            ProgramInfo program = new ProgramInfo();
            root.accept(bv, program);
            RegisterAllocator allocator = new RegisterAllocator();
            Emitter cv = new Emitter();

            for (FunctionInfo f : program.functions) {
                AllocationResult alloc = allocator.allocate(f);
                cv.emitFunction(f, alloc);
            }

            for (String line : cv.output.lines) {
                System.out.println(line);
            }
        } catch (ParseException e) {
            System.err.println("Parse error: " + e);
            System.exit(1);
        } catch (Exception e) {
            System.err.println("Compilation error: " + e);
            System.exit(1);
        }
    }
}

class EmissionResult {
    public ArrayList<String> lines = new ArrayList<String>();
}

class ProgramInfo {
    public ArrayList<FunctionInfo> functions = new ArrayList<FunctionInfo>();
}

class FunctionInfo {
    public String name = "";
    public ArrayList<String> params = new ArrayList<String>();
    public ArrayList<InstrInfo> instructions = new ArrayList<InstrInfo>();
    public HashMap<String, Integer> labelToIndex = new HashMap<String, Integer>();
    public String returnId = "";
    public LinkedHashSet<String> variables = new LinkedHashSet<String>();
}

class InstrInfo {
    public String kind;
    public String dst = "";
    public String first = "";
    public String second = "";
    public String label = "";
    public String funcName = "";
    public String stringValue = "";
    public int intValue = 0;
    public int offset = 0;
    public ArrayList<String> args = new ArrayList<String>();
    public LinkedHashSet<String> use = new LinkedHashSet<String>();
    public LinkedHashSet<String> def = new LinkedHashSet<String>();
    public ArrayList<Integer> succ = new ArrayList<Integer>();
    public LinkedHashSet<String> in = new LinkedHashSet<String>();
    public LinkedHashSet<String> out = new LinkedHashSet<String>();

    public LinkedHashSet<String> uses() {
        if (!use.isEmpty()) {
            return use;
        }

        return rawUse();
    }

    public LinkedHashSet<String> defs() {
        if (!def.isEmpty()) {
            return def;
        }

        return rawDef();
    }

    public LinkedHashSet<String> rawUse() {
        LinkedHashSet<String> out = new LinkedHashSet<String>();

        if (kind.equals("move") || kind.equals("alloc") || kind.equals("print") || kind.equals("if0")) {
            out.add(first);
        } else if (kind.equals("add") || kind.equals("sub") || kind.equals("mul") || kind.equals("lt")) {
            out.add(first);
            out.add(second);
        } else if (kind.equals("load")) {
            out.add(first);
        } else if (kind.equals("store")) {
            out.add(first);
            out.add(second);
        } else if (kind.equals("call")) {
            out.add(first);
            out.addAll(args);
        }

        return out;
    }

    public LinkedHashSet<String> rawDef() {
        LinkedHashSet<String> out = new LinkedHashSet<String>();

        if (!dst.equals("")) {
            out.add(dst);
        }

        return out;
    }
}

class BuildVisitor extends GJDepthFirst<Void, ProgramInfo> {
    private FunctionInfo currentFunction = null;

    public Void visit(Program n, ProgramInfo program) {
        n.f0.accept(this, program);
        return null;
    }

    public Void visit(NodeListOptional n, ProgramInfo program) {
        if (n.present()) {
            Enumeration<Node> nodeListEnum = n.elements();

            while (nodeListEnum.hasMoreElements()) {
                nodeListEnum.nextElement().accept(this, program);
            }
        }

        return null;
    }

    public Void visit(FunctionDeclaration n, ProgramInfo program) {
        FunctionInfo f = new FunctionInfo();
        f.name = n.f1.f0.toString();
        currentFunction = f;

        if (n.f3.present()) {
            Enumeration<Node> params = n.f3.elements();

            while (params.hasMoreElements()) {
                String p = ((Identifier) params.nextElement()).f0.toString();
                f.params.add(p);
                f.variables.add(p);
            }
        }

        n.f5.accept(this, program);
        program.functions.add(f);
        currentFunction = null;
        return null;
    }

    public Void visit(Block n, ProgramInfo program) {
        n.f0.accept(this, program);
        currentFunction.returnId = n.f2.f0.toString();
        currentFunction.variables.add(currentFunction.returnId);
        return null;
    }

    public Void visit(Instruction n, ProgramInfo program) {
        n.f0.choice.accept(this, program);
        return null;
    }

    private void addInstruction(InstrInfo i) {
        currentFunction.instructions.add(i);
        currentFunction.variables.addAll(i.uses());
        currentFunction.variables.addAll(i.defs());
    }

    public Void visit(LabelWithColon n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "label";
        i.label = n.f0.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(SetInteger n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "const";
        i.dst = n.f0.f0.toString();
        i.intValue = Integer.parseInt(n.f2.f0.toString());
        addInstruction(i);
        return null;
    }

    public Void visit(SetFuncName n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "func";
        i.dst = n.f0.f0.toString();
        i.funcName = n.f3.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Add n, ProgramInfo program) {
        addBinary("add", n.f0.f0.toString(), n.f2.f0.toString(), n.f4.f0.toString());
        return null;
    }

    public Void visit(Subtract n, ProgramInfo program) {
        addBinary("sub", n.f0.f0.toString(), n.f2.f0.toString(), n.f4.f0.toString());
        return null;
    }

    public Void visit(Multiply n, ProgramInfo program) {
        addBinary("mul", n.f0.f0.toString(), n.f2.f0.toString(), n.f4.f0.toString());
        return null;
    }

    public Void visit(LessThan n, ProgramInfo program) {
        addBinary("lt", n.f0.f0.toString(), n.f2.f0.toString(), n.f4.f0.toString());
        return null;
    }

    private void addBinary(String kind, String dst, String first, String second) {
        InstrInfo i = new InstrInfo();
        i.kind = kind;
        i.dst = dst;
        i.first = first;
        i.second = second;
        addInstruction(i);
    }

    public Void visit(Load n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "load";
        i.dst = n.f0.f0.toString();
        i.first = n.f3.f0.toString();
        i.offset = Integer.parseInt(n.f5.f0.toString());
        addInstruction(i);
        return null;
    }

    public Void visit(Store n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "store";
        i.first = n.f1.f0.toString();
        i.offset = Integer.parseInt(n.f3.f0.toString());
        i.second = n.f6.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Move n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "move";
        i.dst = n.f0.f0.toString();
        i.first = n.f2.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Alloc n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "alloc";
        i.dst = n.f0.f0.toString();
        i.first = n.f4.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Print n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "print";
        i.first = n.f2.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(ErrorMessage n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "error";
        i.stringValue = n.f2.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Goto n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "goto";
        i.label = n.f1.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(IfGoto n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "if0";
        i.first = n.f1.f0.toString();
        i.label = n.f3.f0.toString();
        addInstruction(i);
        return null;
    }

    public Void visit(Call n, ProgramInfo program) {
        InstrInfo i = new InstrInfo();
        i.kind = "call";
        i.dst = n.f0.f0.toString();
        i.first = n.f3.f0.toString();

        if (n.f5.present()) {
            Enumeration<Node> args = n.f5.elements();

            while (args.hasMoreElements()) {
                i.args.add(((Identifier) args.nextElement()).f0.toString());
            }
        }

        addInstruction(i);
        return null;
    }
}

class AllocationResult {
    public HashMap<String, String> registerTable = new LinkedHashMap<String, String>();
    public ArrayList<String> usedRegisters = new ArrayList<String>();
    public HashMap<String, String> saveTable = new LinkedHashMap<String, String>();
}

class Interval {
    public String id;
    public int first;
    public int second;
    public String register = "";
    public boolean spansCall = false;

    public Interval(String name) {
        id = name;
        first = Integer.MAX_VALUE;
        second = -1;
    }
}

class RegisterAllocator {
    private static final ArrayList<String> calleeSavedRegisters = new ArrayList<String>(Arrays.asList("s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "s9", "s10", "s11"));
    private static final ArrayList<String> callerSavedRegisters = new ArrayList<String>(Arrays.asList("t2", "t3", "t4", "t5"));

    public AllocationResult allocate(FunctionInfo f) {
        computeUseDef(f);
        computeSuccessors(f);
        computeLiveness(f);

        while (eliminateDeadCode(f)) {
            computeUseDef(f);
            computeSuccessors(f);
            computeLiveness(f);
        }

        return allocateWithChordalColoring(f);
    }

    public void computeUseDef(FunctionInfo f) {
        f.variables.clear();
        f.variables.add(f.returnId);
        f.labelToIndex.clear();
        int n = f.instructions.size();

        for (int i = 0; i < n; i++) {
            InstrInfo inst = f.instructions.get(i);
            inst.use = inst.rawUse();
            inst.def = inst.rawDef();
            f.variables.addAll(inst.use);
            f.variables.addAll(inst.def);

            if (inst.kind.equals("label")) {
                f.labelToIndex.put(inst.label, i);
            }
        }
    }

    public void computeSuccessors(FunctionInfo f) {
        int n = f.instructions.size();

        for (int i = 0; i < n; i++) {
            InstrInfo inst = f.instructions.get(i);
            inst.succ.clear();

            if (inst.kind.equals("goto")) {
                inst.succ.add(f.labelToIndex.get(inst.label));
            } else if (inst.kind.equals("if0")) {
                inst.succ.add(f.labelToIndex.get(inst.label));

                if (i + 1 < n) {
                    inst.succ.add(i + 1);
                }
            } else if (i + 1 < n) {
                inst.succ.add(i + 1);
            }
        }
    }

    public void computeLiveness(FunctionInfo f) {
        for (InstrInfo inst : f.instructions) {
            inst.in.clear();
            inst.out.clear();
        }

        boolean changed = true;

        while (changed) {
            changed = false;

            for (int i = f.instructions.size() - 1; i >= 0; i--) {
                InstrInfo inst = f.instructions.get(i);
                LinkedHashSet<String> oldIn = new LinkedHashSet<String>(inst.in);
                LinkedHashSet<String> oldOut = new LinkedHashSet<String>(inst.out);
                inst.out.clear();

                for (Integer s : inst.succ) {
                    inst.out.addAll(f.instructions.get(s).in);
                }

                if (i == f.instructions.size() - 1) {
                    inst.out.add(f.returnId);
                }

                LinkedHashSet<String> in = new LinkedHashSet<String>();
                in.addAll(inst.use);
                LinkedHashSet<String> keep = new LinkedHashSet<String>();
                keep.addAll(inst.out);
                keep.removeAll(inst.def);
                in.addAll(keep);
                inst.in = in;

                if (!oldIn.equals(inst.in) || !oldOut.equals(inst.out)) {
                    changed = true;
                }
            }
        }
    }

    public boolean eliminateDeadCode(FunctionInfo f) {
        boolean changed = false;
        ArrayList<InstrInfo> kept = new ArrayList<InstrInfo>();

        for (InstrInfo inst : f.instructions) {
            if (isDeadPureDef(f, inst)) {
                changed = true;
            } else {
                kept.add(inst);
            }
        }

        if (changed) {
            f.instructions = kept;
        }

        return changed;
    }

    private boolean isDeadPureDef(FunctionInfo f, InstrInfo inst) {
        if (inst.dst.equals("") || inst.dst.equals(f.returnId) || inst.out.contains(inst.dst)) {
            return false;
        }

        return inst.kind.equals("const") || inst.kind.equals("func") || inst.kind.equals("move") || inst.kind.equals("add") || inst.kind.equals("sub") || inst.kind.equals("mul") || inst.kind.equals("lt");
    }

    public ArrayList<Interval> buildIntervals(FunctionInfo f) {
        int n = f.instructions.size();
        LinkedHashMap<String, Interval> rangeTable = new LinkedHashMap<String, Interval>();

        for (String v : f.variables) {
            rangeTable.put(v, new Interval(v));
        }

        for (String p : f.params) {
            touch(rangeTable.get(p), 0);
        }

        touch(rangeTable.get(f.returnId), n);

        for (int i = 0; i < n; i++) {
            InstrInfo inst = f.instructions.get(i);
            LinkedHashSet<String> all = new LinkedHashSet<String>();
            all.addAll(inst.in);
            all.addAll(inst.out);
            all.addAll(inst.use);
            all.addAll(inst.def);

            for (String v : all) {
                touch(rangeTable.get(v), i);
            }
        }

        ArrayList<Interval> ranges = new ArrayList<Interval>();

        for (Interval r : rangeTable.values()) {
            if (r.second >= 0) {
                ranges.add(r);
            }
        }

        markCallSpanningIntervals(f, ranges);
        return ranges;
    }

    public AllocationResult allocateWithChordalColoring(FunctionInfo f) {
        LinkedHashMap<String, LinkedHashSet<String>> graph = buildInterferenceGraph(f);
        LinkedHashSet<String> callSpanning = findCallSpanningVariables(f);
        ArrayList<String> order = maximumCardinalitySearch(graph);
        HashMap<String, String> color = new LinkedHashMap<String, String>();

        for (int i = order.size() - 1; i >= 0; i--) {
            String var = order.get(i);
            ArrayList<String> choices = registerChoices(callSpanning.contains(var));
            LinkedHashSet<String> unavailable = new LinkedHashSet<String>();

            for (String neighbor : graph.get(var)) {
                if (color.containsKey(neighbor)) {
                    unavailable.add(color.get(neighbor));
                }
            }

            for (String reg : choices) {
                if (!unavailable.contains(reg)) {
                    color.put(var, reg);
                    break;
                }
            }
        }

        AllocationResult result = new AllocationResult();

        for (String var : color.keySet()) {
            result.registerTable.put(var, color.get(var));
        }

        LinkedHashSet<String> used = new LinkedHashSet<String>(result.registerTable.values());
        result.usedRegisters.addAll(used);

        for (int i = 0; i < result.usedRegisters.size(); i++) {
            result.saveTable.put(result.usedRegisters.get(i), freshSaveName(f.variables, i));
        }

        return result;
    }

    private LinkedHashMap<String, LinkedHashSet<String>> buildInterferenceGraph(FunctionInfo f) {
        LinkedHashMap<String, LinkedHashSet<String>> graph = new LinkedHashMap<String, LinkedHashSet<String>>();

        for (String var : f.variables) {
            graph.put(var, new LinkedHashSet<String>());
        }

        for (InstrInfo inst : f.instructions) {
            addClique(graph, inst.in);
            addClique(graph, inst.out);

            for (String d : inst.def) {
                for (String live : inst.out) {
                    if (!(inst.kind.equals("move") && live.equals(inst.first))) {
                        addEdge(graph, d, live);
                    }
                }
            }
        }

        return graph;
    }

    private void addClique(LinkedHashMap<String, LinkedHashSet<String>> graph, LinkedHashSet<String> vars) {
        ArrayList<String> list = new ArrayList<String>(vars);

        for (int i = 0; i < list.size(); i++) {
            for (int j = i + 1; j < list.size(); j++) {
                addEdge(graph, list.get(i), list.get(j));
            }
        }
    }

    private void addEdge(LinkedHashMap<String, LinkedHashSet<String>> graph, String a, String b) {
        if (a.equals(b)) {
            return;
        }

        if (!graph.containsKey(a)) {
            graph.put(a, new LinkedHashSet<String>());
        }

        if (!graph.containsKey(b)) {
            graph.put(b, new LinkedHashSet<String>());
        }

        graph.get(a).add(b);
        graph.get(b).add(a);
    }

    private LinkedHashSet<String> findCallSpanningVariables(FunctionInfo f) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();

        for (InstrInfo inst : f.instructions) {
            if (inst.kind.equals("call")) {
                for (String var : inst.out) {
                    if (!var.equals(inst.dst)) {
                        out.add(var);
                    }
                }
            }
        }

        return out;
    }

    private ArrayList<String> maximumCardinalitySearch(LinkedHashMap<String, LinkedHashSet<String>> graph) {
        ArrayList<String> order = new ArrayList<String>();
        HashMap<String, Integer> weight = new HashMap<String, Integer>();
        LinkedHashSet<String> unnumbered = new LinkedHashSet<String>(graph.keySet());

        for (String v : graph.keySet()) {
            weight.put(v, 0);
        }

        while (!unnumbered.isEmpty()) {
            String best = null;
            int bestWeight = -1;
            int bestDegree = -1;

            for (String v : unnumbered) {
                int w = weight.get(v);
                int degree = graph.get(v).size();

                if (best == null || w > bestWeight || (w == bestWeight && degree > bestDegree)) {
                    best = v;
                    bestWeight = w;
                    bestDegree = degree;
                }
            }

            order.add(best);
            unnumbered.remove(best);

            for (String neighbor : graph.get(best)) {
                if (unnumbered.contains(neighbor)) {
                    weight.put(neighbor, weight.get(neighbor) + 1);
                }
            }
        }

        return order;
    }

    private ArrayList<String> registerChoices(boolean callSpanning) {
        ArrayList<String> choices = new ArrayList<String>();

        if (!callSpanning) {
            choices.addAll(callerSavedRegisters);
        }

        choices.addAll(calleeSavedRegisters);
        return choices;
    }

    private boolean hasCall(FunctionInfo f) {
        for (InstrInfo inst : f.instructions) {
            if (inst.kind.equals("call")) {
                return true;
            }
        }

        return false;
    }

    public AllocationResult allocateWithLinearScan(FunctionInfo f, ArrayList<Interval> intervals) {
        Collections.sort(intervals, new Comparator<Interval>() {
            public int compare(Interval a, Interval b) {
                if (a.first != b.first) {
                    return a.first - b.first;
                }
                
                return a.second - b.second;
            }
        });

        ArrayList<Interval> active = new ArrayList<Interval>();
        ArrayDeque<String> freeCallerSaved = new ArrayDeque<String>();
        ArrayDeque<String> freeCalleeSaved = new ArrayDeque<String>();

        for (String r : callerSavedRegisters) {
            freeCallerSaved.add(r);
        }

        for (String r : calleeSavedRegisters) {
            freeCalleeSaved.add(r);
        }

        for (Interval cur : intervals) {
            expire(active, freeCallerSaved, freeCalleeSaved, cur.first);
            String reg = getFreeRegister(cur, freeCallerSaved, freeCalleeSaved);

            if (!reg.equals("")) {
                cur.register = reg;
                insertActive(active, cur);
            } else {
                Interval spill = chooseSpill(active, cur);

                if (spill.second > cur.second) {
                    cur.register = spill.register;
                    spill.register = "";
                    active.remove(spill);
                    insertActive(active, cur);
                }
            }
        }

        AllocationResult result = new AllocationResult();

        for (Interval r : intervals) {
            if (!r.register.equals("")) {
                result.registerTable.put(r.id, r.register);
            }
        }

        LinkedHashSet<String> used = new LinkedHashSet<String>(result.registerTable.values());
        result.usedRegisters.addAll(used);

        for (int i = 0; i < result.usedRegisters.size(); i++) {
            result.saveTable.put(result.usedRegisters.get(i), freshSaveName(f.variables, i));
        }

        return result;
    }

    private void touch(Interval r, int pos) {
        r.first = Math.min(r.first, pos);
        r.second = Math.max(r.second, pos);
    }

    private void expire(ArrayList<Interval> active, ArrayDeque<String> freeCallerSaved, ArrayDeque<String> freeCalleeSaved, int start) {
        int i = 0;

        while (i < active.size()) {
            Interval r = active.get(i);

            if (r.second >= start) {
                return;
            }

            if (isCalleeSaved(r.register)) {
                freeCalleeSaved.add(r.register);
            } else {
                freeCallerSaved.add(r.register);
            }

            active.remove(i);
        }
    }

    private void insertActive(ArrayList<Interval> active, Interval cur) {
        int i = 0;

        while (i < active.size() && active.get(i).second <= cur.second) {
            i++;
        }

        active.add(i, cur);
    }

    private void markCallSpanningIntervals(FunctionInfo f, ArrayList<Interval> intervals) {
        ArrayList<Integer> callPositions = new ArrayList<Integer>();

        for (int i = 0; i < f.instructions.size(); i++) {
            if (f.instructions.get(i).kind.equals("call")) {
                callPositions.add(i);
            }
        }

        for (Interval interval : intervals) {
            for (Integer callPos : callPositions) {
                if (interval.first <= callPos && callPos < interval.second) {
                    interval.spansCall = true;
                }
            }
        }
    }

    private String getFreeRegister(Interval cur, ArrayDeque<String> freeCallerSaved, ArrayDeque<String> freeCalleeSaved) {
        if (!cur.spansCall && !freeCallerSaved.isEmpty()) {
            return freeCallerSaved.poll();
        }

        if (!freeCalleeSaved.isEmpty()) {
            return freeCalleeSaved.poll();
        }

        return "";
    }

    private Interval chooseSpill(ArrayList<Interval> active, Interval cur) {
        Interval best = cur;

        for (Interval candidate : active) {
            if (cur.spansCall && !isCalleeSaved(candidate.register)) {
                continue;
            }

            if (candidate.second > best.second) {
                best = candidate;
            }
        }

        return best;
    }

    private boolean isCalleeSaved(String reg) {
        return reg.startsWith("s");
    }

    private String freshSaveName(Set<String> vars, int i) {
        String base = "stack_save_" + i;
        String name = base;
        int extra = 0;

        while (vars.contains(name)) {
            name = base + "_" + extra;
            extra++;
        }

        return name;
    }

}

class Emitter {
    public EmissionResult output = new EmissionResult();
    private AllocationResult alloc;
    private FunctionInfo currentFunction;
    private int functionCount = 0;
    private HashMap<String, String> rematerialize = new HashMap<String, String>();

    public void emitFunction(FunctionInfo f, AllocationResult allocation) {
        alloc = allocation;
        currentFunction = f;
        rematerialize = findRematerializableValues(f);
        boolean preserveCalleeSaved = functionCount > 0;
        String header = "func " + f.name + "(";
        boolean needsSpace = false;

        for (int i = 6; i < f.params.size(); i++) {
            if (needsSpace) {
                header += " ";
            }

            header += f.params.get(i);
            needsSpace = true;
        }

        header += ")";
        output.lines.add(header);

        if (preserveCalleeSaved) {
            for (String r : alloc.usedRegisters) {
                if (isCalleeSaved(r)) {
                    output.lines.add(alloc.saveTable.get(r) + " = " + r);
                }
            }
        }

        for (int i = 0; i < f.params.size(); i++) {
            String p = f.params.get(i);
            String source = i < 6 ? "a" + (i + 2) : p;

            if (alloc.registerTable.containsKey(p)) {
                output.lines.add(alloc.registerTable.get(p) + " = " + source);
            } else if (i < 6 && isVariableNeeded(p)) {
                output.lines.add(p + " = " + source);
            }
        }

        for (InstrInfo inst : f.instructions) {
            emitInstruction(inst);
        }

        if (alloc.registerTable.containsKey(f.returnId)) {
            output.lines.add(f.returnId + " = " + alloc.registerTable.get(f.returnId));
        }

        if (preserveCalleeSaved) {
            for (String r : alloc.usedRegisters) {
                if (isCalleeSaved(r)) {
                    output.lines.add(r + " = " + alloc.saveTable.get(r));
                }
            }
        }

        output.lines.add("return " + f.returnId);
        output.lines.add("");
        functionCount++;
    }

    private void emitInstruction(InstrInfo i) {
        if (i.kind.equals("label")) {
            output.lines.add(i.label + ":");
        } else if (i.kind.equals("const")) {
            writeSimpleDef(i.dst, Integer.toString(i.intValue), i);
        } else if (i.kind.equals("func")) {
            writeSimpleDef(i.dst, "@" + i.funcName, i);
        } else if (i.kind.equals("move")) {
            emitMove(i.dst, i.first, i);
        } else if (i.kind.equals("add") || i.kind.equals("sub") || i.kind.equals("mul") || i.kind.equals("lt")) {
            load(i.first, "t0");
            load(i.second, "t1");
            String op = "+";

            if (i.kind.equals("sub")) {
                op = "-";
            } else if (i.kind.equals("mul")) {
                op = "*";
            } else if (i.kind.equals("lt")) {
                op = "<";
            }

            String dstReg = defReg(i.dst);
            output.lines.add(dstReg + " = t0 " + op + " t1");
            storeIfSpilled(i.dst, dstReg, i);
        } else if (i.kind.equals("load")) {
            load(i.first, "t0");
            String dstReg = defReg(i.dst);
            output.lines.add(dstReg + " = [t0 + " + i.offset + "]");
            storeIfSpilled(i.dst, dstReg, i);
        } else if (i.kind.equals("store")) {
            load(i.first, "t0");
            String value = valueReg(i.second, "t1");
            output.lines.add("[t0 + " + i.offset + "] = " + value);
        } else if (i.kind.equals("alloc")) {
            load(i.first, "t0");
            String dstReg = defReg(i.dst);
            output.lines.add(dstReg + " = alloc(t0)");
            storeIfSpilled(i.dst, dstReg, i);
        } else if (i.kind.equals("print")) {
            load(i.first, "t0");
            output.lines.add("print(t0)");
        } else if (i.kind.equals("error")) {
            output.lines.add("error(" + i.stringValue + ")");
        } else if (i.kind.equals("goto")) {
            output.lines.add("goto " + i.label);
        } else if (i.kind.equals("if0")) {
            load(i.first, "t0");
            output.lines.add("if0 t0 goto " + i.label);
        } else if (i.kind.equals("call")) {
            ArrayList<String> extraArgs = new ArrayList<String>();

            for (int argIndex = 0; argIndex < i.args.size(); argIndex++) {
                String arg = i.args.get(argIndex);

                if (argIndex < 6) {
                    moveToArgumentRegister(arg, "a" + (argIndex + 2));
                } else {
                    syncIdentifier(arg);
                    extraArgs.add(arg);
                }
            }

            load(i.first, "t0");
            String dstReg = defReg(i.dst);
            output.lines.add(dstReg + " = call t0(" + joinArgs(extraArgs) + ")");
            storeIfSpilled(i.dst, dstReg, i);
        }
    }

    private void writeSimpleDef(String dst, String rhs, InstrInfo inst) {
        if (alloc.registerTable.containsKey(dst)) {
            output.lines.add(alloc.registerTable.get(dst) + " = " + rhs);
        } else {
            output.lines.add("t0 = " + rhs);
            storeIfSpilled(dst, "t0", inst);
        }
    }

    private void emitMove(String dst, String src, InstrInfo inst) {
        if (dst.equals(src)) {
            return;
        }

        boolean dstReg = alloc.registerTable.containsKey(dst);
        boolean srcReg = alloc.registerTable.containsKey(src);

        if (dstReg && srcReg) {
            String d = alloc.registerTable.get(dst);
            String s = alloc.registerTable.get(src);

            if (!d.equals(s)) {
                output.lines.add(d + " = " + s);
            }
        } else if (dstReg) {
            output.lines.add(alloc.registerTable.get(dst) + " = " + src);
        } else if (srcReg) {
            storeIfSpilled(dst, alloc.registerTable.get(src), inst);
        } else {
            output.lines.add("t0 = " + src);
            storeIfSpilled(dst, "t0", inst);
        }
    }

    private String defReg(String dst) {
        if (alloc.registerTable.containsKey(dst)) {
            return alloc.registerTable.get(dst);
        }

        return "t0";
    }

    private void storeIfSpilled(String dst, String from, InstrInfo inst) {
        if (!alloc.registerTable.containsKey(dst) && needsStoredValue(dst, inst)) {
            output.lines.add(dst + " = " + from);
        }
    }

    private boolean needsStoredValue(String dst, InstrInfo inst) {
        return dst.equals(currentFunction.returnId) || inst.out.contains(dst);
    }

    private boolean isVariableNeeded(String id) {
        return id.equals(currentFunction.returnId) || currentFunction.variables.contains(id);
    }

    private void load(String id, String scratch) {
        if (alloc.registerTable.containsKey(id)) {
            String reg = alloc.registerTable.get(id);

            if (!reg.equals(scratch)) {
                output.lines.add(scratch + " = " + reg);
            }
        } else if (rematerialize.containsKey(id)) {
            output.lines.add(scratch + " = " + rematerialize.get(id));
        } else {
            output.lines.add(scratch + " = " + id);
        }
    }

    private String valueReg(String id, String scratch) {
        if (alloc.registerTable.containsKey(id)) {
            return alloc.registerTable.get(id);
        }

        if (rematerialize.containsKey(id)) {
            output.lines.add(scratch + " = " + rematerialize.get(id));
            return scratch;
        }

        output.lines.add(scratch + " = " + id);
        return scratch;
    }

    private void syncIdentifier(String id) {
        if (alloc.registerTable.containsKey(id)) {
            output.lines.add(id + " = " + alloc.registerTable.get(id));
        }
    }

    private void moveToArgumentRegister(String id, String argReg) {
        if (alloc.registerTable.containsKey(id)) {
            output.lines.add(argReg + " = " + alloc.registerTable.get(id));
        } else if (rematerialize.containsKey(id)) {
            output.lines.add(argReg + " = " + rematerialize.get(id));
        } else {
            output.lines.add(argReg + " = " + id);
        }
    }

    private String joinArgs(ArrayList<String> args) {
        String result = "";

        for (int i = 0; i < args.size(); i++) {
            if (i > 0) {
                result += " ";
            }

            result += args.get(i);
        }

        return result;
    }

    private boolean isCalleeSaved(String r) {
        return r.startsWith("s");
    }

    private HashMap<String, String> findRematerializableValues(FunctionInfo f) {
        HashMap<String, Integer> defCount = new HashMap<String, Integer>();
        HashMap<String, String> value = new HashMap<String, String>();

        for (InstrInfo inst : f.instructions) {
            if (!inst.dst.equals("")) {
                defCount.put(inst.dst, defCount.containsKey(inst.dst) ? defCount.get(inst.dst) + 1 : 1);

                if (inst.kind.equals("const")) {
                    value.put(inst.dst, Integer.toString(inst.intValue));
                } else if (inst.kind.equals("func")) {
                    value.put(inst.dst, "@" + inst.funcName);
                } else {
                    value.remove(inst.dst);
                }
            }
        }

        HashMap<String, String> result = new HashMap<String, String>();

        for (String id : value.keySet()) {
            if (defCount.containsKey(id) && defCount.get(id) == 1 && !alloc.registerTable.containsKey(id)) {
                result.put(id, value.get(id));
            }
        }

        return result;
    }
}