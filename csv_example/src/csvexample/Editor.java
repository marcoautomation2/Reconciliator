package csvexample;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

final class Editor{
  private final JFrame frame= new JFrame("CSV Example");
  private final DefaultTableModel cells= new DefaultTableModel();
  private final JTable table= new JTable(cells);
  private Optional<Path> file= Optional.empty();
  private String saved;
  Editor(Optional<Path> file){
    var buttons= new JPanel(new FlowLayout(FlowLayout.LEFT));
    buttons.add(button("open", this::open));
    buttons.add(button("save", this::save));
    buttons.add(button("addRow", () -> cells.addRow(new Object[cells.getColumnCount()])));
    buttons.add(button("addColumn", () -> cells.addColumn(name(cells.getColumnCount()))));
    buttons.add(button("eradicateAll", this::unregister));
    var field= (JTextField)((DefaultCellEditor)table.getDefaultEditor(Object.class)).getComponent();
    field.getDocument().putProperty("filterNewlines", false);
    table.getTableHeader().setReorderingAllowed(false);
    frame.add(buttons, BorderLayout.NORTH);
    frame.add(new JScrollPane(table), BorderLayout.CENTER);
    frame.setIconImage(Main.icon());
    frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    frame.addWindowListener(new WindowAdapter(){
      @Override public void windowClosing(WindowEvent e){ typed(); if (discarded()){ System.exit(0); } }
    });
    frame.setSize(720, 480);
    frame.setLocationByPlatform(true);
    displayed(",,\n");
    frame.setVisible(true);
    file.ifPresent(this::read);
  }
  private JButton button(String text, Runnable action){
    var res= new JButton(text);
    res.addActionListener(_ -> { typed(); action.run(); });
    return res;
  }
  private void typed(){ if (table.isEditing()){ table.getCellEditor().stopCellEditing(); } }
  private static String name(int column){ return String.valueOf((char)('A' + column % 26)); }
  private boolean discarded(){ return text().equals(saved) || sure("Changes that are not saved are lost. Continue?"); }
  private boolean sure(Object question){ return JOptionPane.showConfirmDialog(frame, question, "CSV Example", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION; }
  private void warned(String message){ JOptionPane.showMessageDialog(frame, Main.wrapped(message), "CSV Example", JOptionPane.WARNING_MESSAGE); }
  private void displayed(String text){
    var rows= rows(text);
    var width= rows.stream().mapToInt(List::size).max().orElse(1);
    cells.setDataVector(new Object[0][0], IntStream.range(0, width).mapToObj(Editor::name).toArray());
    rows.forEach(r -> cells.addRow(r.toArray()));
    saved = text;
    saved = text();
  }
  private void named(Path path){
    file = Optional.of(path);
    frame.setTitle(path.getFileName()+" - CSV Example");
  }
  private void open(){
    if (!discarded()){ return; }
    var chooser= new JFileChooser();
    if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION){ read(chooser.getSelectedFile().toPath()); }
  }
  private void read(Path from){
    try{ displayed(Files.readString(from)); }
    catch (IOException e){ warned("Can not open "+from+"\n"+e); return; }
    named(from);
  }
  private void save(){
    if (file.isPresent()){ write(file.get()); return; }
    var chooser= new JFileChooser();
    if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION){ return; }
    var chosen= chooser.getSelectedFile().toPath();
    if (!Files.exists(chosen) || sure(Main.wrapped("Replace "+chosen+"?"))){ write(chosen); }
  }
  private void write(Path to){
    var text= text();
    try{ Files.writeString(to, text); }
    catch (IOException e){ warned("Can not save "+to+"\n"+e); return; }
    saved = text;
    named(to);
  }
  private void unregister(){
    if (!sure("Stop opening .csv files with CSV Example, and close every window of CSV Example?\nChanges that are not saved are lost.")){ return; }
    try{ Main.unregister(); }
    catch (Main.CanNotOpen e){ warned(e.getMessage()); return; }
    Main.withoutFonts();
    var launcher= ProcessHandle.current().info().command();
    var own= Stream.concat(Stream.of(ProcessHandle.current()), ProcessHandle.current().parent().stream()).toList();
    ProcessHandle.allProcesses().filter(p -> !own.contains(p) && p.info().command().equals(launcher)).forEach(ProcessHandle::destroy);
    System.exit(0);
  }
  private String text(){
    var end= saved.contains("\r\n") ? "\r\n" : "\n";
    return (saved.startsWith("\uFEFF") ? "\uFEFF" : "")+IntStream.range(0, cells.getRowCount()).mapToObj(r -> row(r)+end).collect(Collectors.joining());
  }
  private String row(int r){ return IntStream.range(0, cells.getColumnCount()).mapToObj(c -> quoted(Objects.toString(cells.getValueAt(r, c), ""))).collect(Collectors.joining(",")); }
  private static String quoted(String cell){ return cell.matches("[^,\"\r\n]*") ? cell : "\""+cell.replace("\"", "\"\"")+"\""; }
  static List<List<String>> rows(String text){
    var rows= new ArrayList<List<String>>();
    var row= new ArrayList<String>();
    var cell= new StringBuilder();
    var inQuotes= false;
    for (var i= text.startsWith("\uFEFF") ? 1 : 0; i < text.length(); i += 1){
      var c= text.charAt(i);
      if (inQuotes && text.startsWith("\"\"", i)){ cell.append('"'); i += 1; continue; }
      if (c == '"' && (inQuotes || cell.isEmpty())){ inQuotes = !inQuotes; continue; }
      if (inQuotes || c != ',' && c != '\n' && c != '\r'){ cell.append(c); continue; }
      if (text.startsWith("\r\n", i)){ continue; }
      row.add(cell.toString());
      cell.setLength(0);
      if (c != ','){ rows.add(List.copyOf(row)); row.clear(); }
    }
    if (!cell.isEmpty() || !row.isEmpty()){ row.add(cell.toString()); rows.add(List.copyOf(row)); }
    return List.copyOf(rows);
  }
}
