package sv2v;

import IR.ParseException;
import IR.SparrowParser;
import IR.registers.Registers;
import IR.visitor.SparrowVConstructor;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;

public class SV2V {
    public static void main(String[] args) {
        try {
            Registers.SetRiscVregs();
            IR.syntaxtree.Program root = new SparrowParser(System.in).Program();
            SparrowVConstructor constructor = new SparrowVConstructor();
            root.accept(constructor);
            sparrowv.Program program = constructor.getProgram();
            SVLayoutVisitor layout = new SVLayoutVisitor();
            program.accept(layout);
            SVCodegenVisitor codegen = new SVCodegenVisitor(layout);
            codegen.emitProgram(program);

            for (String line : codegen.lines) {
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

class SVFunctionFrame {
    public final String name;
    public final String asmName;
    public final LinkedHashSet<String> params = new LinkedHashSet<String>();
    public final LinkedHashSet<String> ids = new LinkedHashSet<String>();
    public final LinkedHashMap<String, Integer> offsets = new LinkedHashMap<String, Integer>();
    public int frameSize = frameHeaderSize();

    public SVFunctionFrame(String functionName, String assemblyName) {
        name = functionName;
        asmName = assemblyName;
    }

    public void addParam(String id) {
        params.add(id);
        ids.add(id);
    }

    public void addId(String id) {
        ids.add(id);
    }

    public void finish() {
        int paramOffset = SVFrameLayout.FIRST_PARAM_OFFSET;

        for (String param : params) {
            offsets.put(param, paramOffset);
            paramOffset += SVFrameLayout.WORD;
        }

        int localOffset = SVFrameLayout.FIRST_LOCAL_OFFSET;

        for (String id : ids) {
            if (!offsets.containsKey(id)) {
                offsets.put(id, localOffset);
                localOffset -= SVFrameLayout.WORD;
            }
        }

        frameSize = Math.max(frameHeaderSize(), -localOffset - SVFrameLayout.WORD);
    }

    public int frameHeaderSize() {
        return 2 * SVFrameLayout.WORD;
    }

    public int offsetOf(String id) {
        Integer offset = offsets.get(id);

        if (offset == null) {
            throw new RuntimeException("unknown identifier " + id + " in " + name);
        }

        return offset.intValue();
    }

    public String label(String raw) {
        return asmName + "__" + SVNames.clean(raw);
    }
}

class SVFrameLayout {
    public static final int WORD = 4;
    public static final int SAVED_FP_OFFSET = -8;
    public static final int SAVED_RA_OFFSET = -4;
    public static final int FIRST_LOCAL_OFFSET = -12;
    public static final int FIRST_PARAM_OFFSET = 0;
    public static final String SCRATCH = "t6";
}

class SVLayoutVisitor extends sparrowv.visitor.DepthFirst {
    public final IdentityHashMap<sparrowv.FunctionDecl, SVFunctionFrame> frames = new IdentityHashMap<sparrowv.FunctionDecl, SVFunctionFrame>();
    public final LinkedHashMap<String, String> functionLabels = new LinkedHashMap<String, String>();
    public final LinkedHashMap<String, String> errorLabels = new LinkedHashMap<String, String>();
    private SVFunctionFrame currentFrame = null;

    public void visit(sparrowv.Program n) {
        int index = 0;

        for (sparrowv.FunctionDecl function : n.funDecls) {
            String functionName = function.functionName.toString();

            if (!functionLabels.containsKey(functionName)) {
                functionLabels.put(functionName, "func_" + index + "_" + SVNames.clean(functionName));
                index++;
            }
        }

        for (sparrowv.FunctionDecl function : n.funDecls) {
            function.accept(this);
        }
    }

    public void visit(sparrowv.FunctionDecl n) {
        String functionName = n.functionName.toString();
        currentFrame = new SVFunctionFrame(functionName, functionLabels.get(functionName));
        frames.put(n, currentFrame);

        for (IR.token.Identifier param : n.formalParameters) {
            currentFrame.addParam(param.toString());
        }

        n.block.accept(this);
        currentFrame.finish();
        currentFrame = null;
    }

    public void visit(sparrowv.Block n) {
        for (sparrowv.Instruction instruction : n.instructions) {
            instruction.accept(this);
        }

        currentFrame.addId(n.return_id.toString());
    }

    public void visit(sparrowv.Move_Id_Reg n) {
        currentFrame.addId(n.lhs.toString());
    }

    public void visit(sparrowv.Move_Reg_Id n) {
        currentFrame.addId(n.rhs.toString());
    }

    public void visit(sparrowv.Call n) {
        for (IR.token.Identifier arg : n.args) {
            currentFrame.addId(arg.toString());
        }
    }

    public void visit(sparrowv.ErrorMessage n) {
        if (!errorLabels.containsKey(n.msg)) {
            errorLabels.put(n.msg, "__sv_msg_" + errorLabels.size());
        }
    }
}

class SVNames {
    public static String clean(String raw) {
        StringBuilder out = new StringBuilder();

        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);

            if (('a' <= c && c <= 'z') || ('A' <= c && c <= 'Z') || ('0' <= c && c <= '9') || c == '_') {
                out.append(c);
            } else {
                out.append('_');
            }
        }

        if (out.length() == 0 || ('0' <= out.charAt(0) && out.charAt(0) <= '9')) {
            out.insert(0, '_');
        }

        return out.toString();
    }
}

class SVCodegenVisitor extends sparrowv.visitor.DepthFirst {
    public final ArrayList<String> lines = new ArrayList<String>();
    private final SVLayoutVisitor layout;
    private SVFunctionFrame currentFrame = null;
    private int branchCounter = 0;

    public SVCodegenVisitor(SVLayoutVisitor programLayout) {
        layout = programLayout;
    }

    public void emitProgram(sparrowv.Program program) {
        emitPrelude();

        if (!program.funDecls.isEmpty()) {
            String entryName = program.funDecls.get(0).functionName.toString();
            lines.add("  jal ra, " + layout.functionLabels.get(entryName));
            lines.add("  li a0, @exit");
            lines.add("  ecall");
            lines.add("");
        }

        program.accept(this);
        emitRuntime();
        emitData();
    }

    public void visit(sparrowv.Program n) {
        for (sparrowv.FunctionDecl function : n.funDecls) {
            function.accept(this);
        }
    }

    public void visit(sparrowv.FunctionDecl n) {
        currentFrame = layout.frames.get(n);
        lines.add(".globl " + currentFrame.asmName);
        lines.add(currentFrame.asmName + ":");
        emitPrologue();
        n.block.accept(this);
        emitEpilogue(n.block.return_id.toString());
        lines.add("");
        currentFrame = null;
    }

    public void visit(sparrowv.Block n) {
        for (sparrowv.Instruction instruction : n.instructions) {
            instruction.accept(this);
        }
    }

    public void visit(sparrowv.LabelInstr n) {
        lines.add(currentFrame.label(n.label.toString()) + ":");
    }

    public void visit(sparrowv.Move_Reg_Integer n) {
        lines.add("  li " + n.lhs + ", " + n.rhs);
    }

    public void visit(sparrowv.Move_Reg_FuncName n) {
        String label = layout.functionLabels.get(n.rhs.toString());

        if (label == null) {
            throw new RuntimeException("unknown function " + n.rhs);
        }

        lines.add("  la " + n.lhs + ", " + label);
    }

    public void visit(sparrowv.Add n) {
        lines.add("  add " + n.lhs + ", " + n.arg1 + ", " + n.arg2);
    }

    public void visit(sparrowv.Subtract n) {
        lines.add("  sub " + n.lhs + ", " + n.arg1 + ", " + n.arg2);
    }

    public void visit(sparrowv.Multiply n) {
        lines.add("  mul " + n.lhs + ", " + n.arg1 + ", " + n.arg2);
    }

    public void visit(sparrowv.LessThan n) {
        lines.add("  slt " + n.lhs + ", " + n.arg1 + ", " + n.arg2);
    }

    public void visit(sparrowv.Load n) {
        emitLoad(n.lhs.toString(), n.base.toString(), n.offset);
    }

    public void visit(sparrowv.Store n) {
        emitStore(n.rhs.toString(), n.base.toString(), n.offset);
    }

    public void visit(sparrowv.Move_Reg_Reg n) {
        if (!n.lhs.toString().equals(n.rhs.toString())) {
            lines.add("  mv " + n.lhs + ", " + n.rhs);
        }
    }

    public void visit(sparrowv.Move_Id_Reg n) {
        storeIdentifier(n.lhs.toString(), n.rhs.toString());
    }

    public void visit(sparrowv.Move_Reg_Id n) {
        loadIdentifier(n.lhs.toString(), n.rhs.toString());
    }

    public void visit(sparrowv.Alloc n) {
        lines.add("  mv a0, " + n.size);
        lines.add("  jal ra, __sv_alloc");
        lines.add("  mv " + n.lhs + ", a0");
    }

    public void visit(sparrowv.Print n) {
        lines.add("  mv a1, " + n.content);
        lines.add("  li a0, @print_int");
        lines.add("  ecall");
        lines.add("  li a1, 10");
        lines.add("  li a0, @print_char");
        lines.add("  ecall");
    }

    public void visit(sparrowv.ErrorMessage n) {
        lines.add("  la a0, " + layout.errorLabels.get(n.msg));
        lines.add("  jal zero, __sv_error");
    }

    public void visit(sparrowv.Goto n) {
        lines.add("  jal zero, " + currentFrame.label(n.label.toString()));
    }

    public void visit(sparrowv.IfGoto n) {
        String fallthrough = currentFrame.asmName + "__sv_if_fallthrough_" + branchCounter;
        branchCounter++;
        lines.add("  bne " + n.condition + ", zero, " + fallthrough);
        lines.add("  jal zero, " + currentFrame.label(n.label.toString()));
        lines.add(fallthrough + ":");
    }

    public void visit(sparrowv.Call n) {
        int byteCount = n.args.size() * 4;

        if (byteCount > 0) {
            adjustStack(-byteCount);
        }

        for (int i = 0; i < n.args.size(); i++) {
            loadIdentifier("a0", n.args.get(i).toString());
            emitStore("a0", "sp", i * 4);
        }

        lines.add("  jalr ra, " + n.callee + ", 0");

        if (byteCount > 0) {
            adjustStack(byteCount);
        }

        lines.add("  mv " + n.lhs + ", a0");
    }

    private void emitPrelude() {
        lines.add("  .equiv @sbrk, 9");
        lines.add("  .equiv @print_string, 4");
        lines.add("  .equiv @print_char, 11");
        lines.add("  .equiv @print_int, 1");
        lines.add("  .equiv @exit, 10");
        lines.add("  .equiv @exit2, 17");
        lines.add("");
    }

    private void emitPrologue() {
        lines.add("  li " + SVFrameLayout.SCRATCH + ", " + currentFrame.frameSize);
        lines.add("  sub sp, sp, " + SVFrameLayout.SCRATCH);
        lines.add("  add " + SVFrameLayout.SCRATCH + ", sp, " + SVFrameLayout.SCRATCH);
        lines.add("  sw fp, " + SVFrameLayout.SAVED_FP_OFFSET + "(" + SVFrameLayout.SCRATCH + ")");
        lines.add("  sw ra, " + SVFrameLayout.SAVED_RA_OFFSET + "(" + SVFrameLayout.SCRATCH + ")");
        lines.add("  mv fp, " + SVFrameLayout.SCRATCH);
    }

    private void emitEpilogue(String returnId) {
        loadIdentifier("a0", returnId);
        lines.add("  lw ra, " + SVFrameLayout.SAVED_RA_OFFSET + "(fp)");
        lines.add("  lw fp, " + SVFrameLayout.SAVED_FP_OFFSET + "(fp)");
        lines.add("  li " + SVFrameLayout.SCRATCH + ", " + currentFrame.frameSize);
        lines.add("  add sp, sp, " + SVFrameLayout.SCRATCH);
        lines.add("  jalr zero, ra, 0");
    }

    private void emitRuntime() {
        lines.add(".globl __sv_error");
        lines.add("__sv_error:");
        lines.add("  mv a1, a0");
        lines.add("  li a0, @print_string");
        lines.add("  ecall");
        lines.add("  li a1, 10");
        lines.add("  li a0, @print_char");
        lines.add("  ecall");
        lines.add("  li a0, @exit");
        lines.add("  ecall");
        lines.add("");
        lines.add(".globl __sv_alloc");
        lines.add("__sv_alloc:");
        lines.add("  mv a1, a0");
        lines.add("  li a0, @sbrk");
        lines.add("  ecall");
        lines.add("  jalr zero, ra, 0");
        lines.add("");
    }

    private void emitData() {
        if (layout.errorLabels.isEmpty()) {
            return;
        }

        lines.add(".data");
        lines.add("");

        for (Map.Entry<String, String> entry : layout.errorLabels.entrySet()) {
            lines.add(".globl " + entry.getValue());
            lines.add(entry.getValue() + ":");
            lines.add("  .asciiz " + entry.getKey());
            lines.add("  .align 2");
            lines.add("");
        }
    }

    private void loadIdentifier(String destinationRegister, String id) {
        emitLoad(destinationRegister, "fp", currentFrame.offsetOf(id));
    }

    private void storeIdentifier(String id, String sourceRegister) {
        emitStore(sourceRegister, "fp", currentFrame.offsetOf(id));
    }

    private void adjustStack(int bytes) {
        if (bytes == 0) {
            return;
        }

        if (fitsImmediate(bytes)) {
            lines.add("  addi sp, sp, " + bytes);
        } else {
            lines.add("  li " + SVFrameLayout.SCRATCH + ", " + Math.abs(bytes));

            if (bytes < 0) {
                lines.add("  sub sp, sp, " + SVFrameLayout.SCRATCH);
            } else {
                lines.add("  add sp, sp, " + SVFrameLayout.SCRATCH);
            }
        }
    }

    private void emitLoad(String destinationRegister, String baseRegister, int offset) {
        if (fitsImmediate(offset)) {
            lines.add("  lw " + destinationRegister + ", " + offset + "(" + baseRegister + ")");
        } else {
            lines.add("  li " + SVFrameLayout.SCRATCH + ", " + offset);
            lines.add("  add " + SVFrameLayout.SCRATCH + ", " + baseRegister + ", " + SVFrameLayout.SCRATCH);
            lines.add("  lw " + destinationRegister + ", 0(" + SVFrameLayout.SCRATCH + ")");
        }
    }

    private void emitStore(String sourceRegister, String baseRegister, int offset) {
        if (fitsImmediate(offset)) {
            lines.add("  sw " + sourceRegister + ", " + offset + "(" + baseRegister + ")");
        } else {
            lines.add("  li " + SVFrameLayout.SCRATCH + ", " + offset);
            lines.add("  add " + SVFrameLayout.SCRATCH + ", " + baseRegister + ", " + SVFrameLayout.SCRATCH);
            lines.add("  sw " + sourceRegister + ", 0(" + SVFrameLayout.SCRATCH + ")");
        }
    }

    private boolean fitsImmediate(int value) {
        return -2048 <= value && value <= 2047;
    }
}
