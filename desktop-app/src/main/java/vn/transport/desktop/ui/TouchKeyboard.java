package vn.transport.desktop.ui;

import javafx.beans.value.ChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.text.Normalizer;
import java.util.*;

/** Mouse/touch keyboard: edits the selected control directly, never the system clipboard. */
public final class TouchKeyboard extends VBox {
 private final Label targetName=ServiceUi.text("Chọn một ô để nhập","section-title"),preview=ServiceUi.text("—","keyboard-preview"),hint=ServiceUi.text("Chạm ô PIN hoặc số tiền để bắt đầu.","muted");
 private final GridPane keys=new GridPane();private final FlowPane tones=new FlowPane(6,6);
 private final ToggleButton numbers=new ToggleButton("123"),letters=new ToggleButton("ABC"),symbols=new ToggleButton("#@");
 private final Button shift=new Button("Chữ hoa"),space=new Button("Khoảng trắng"),back=new Button("⌫"),clear=new Button("Xóa hết");
 private final List<ButtonBase> inputKeys=new ArrayList<>();
 private TextInputControl target;private Scene owner;private boolean uppercase;private String mode="123";private boolean rebuilding;
 private final ChangeListener<String> textListener=(o,a,b)->updatePreview();
 private final ChangeListener<Boolean> disabledListener=(o,a,b)->updateAvailability();
 public TouchKeyboard(){
  preview.setId("keyboard-preview");targetName.setId("keyboard-target");shift.setId("keyboard-shift");setId("touch-keyboard");getStyleClass().add("touch-keyboard");setSpacing(10);setPrefWidth(264);setMinWidth(250);setMaxWidth(264);
  ToggleGroup group=new ToggleGroup();for(ToggleButton button:List.of(numbers,letters,symbols)){button.setToggleGroup(group);button.setFocusTraversable(false);button.getStyleClass().add("keyboard-mode");}
  numbers.setSelected(true);numbers.setId("keyboard-numbers");letters.setId("keyboard-letters");symbols.setId("keyboard-symbols");
  numbers.setOnAction(e->setMode("123"));letters.setOnAction(e->setMode("ABC"));symbols.setOnAction(e->setMode("#@"));
  HBox modes=new HBox(6,numbers,letters,symbols);for(var button:modes.getChildren()){HBox.setHgrow(button,Priority.ALWAYS);((Region)button).setMaxWidth(Double.MAX_VALUE);}
  keys.setHgap(8);keys.setVgap(8);keys.setAlignment(Pos.TOP_CENTER);
  String[] names={"Á","À","Ả","Ã","Ạ"};int[] accents={0x301,0x300,0x309,0x303,0x323};
  for(int i=0;i<names.length;i++){int accent=accents[i];Button key=key(names[i],()->accent(accent));key.getStyleClass().add("tone-key");tones.getChildren().add(key);}
  shift.setOnAction(e->{uppercase=!uppercase;render();});shift.setFocusTraversable(false);shift.getStyleClass().add("keyboard-action");
  space.setId("keyboard-space");space.setOnAction(e->insert(" "));space.setFocusTraversable(false);space.getStyleClass().add("keyboard-action");
  back.setId("keyboard-backspace");back.setOnAction(e->backspace());clear.setId("keyboard-clear");clear.setOnAction(e->{if(editable()){target.clear();target.requestFocus();}});
  for(Button button:List.of(back,clear)){button.setFocusTraversable(false);button.getStyleClass().add("keyboard-action");button.setMaxWidth(Double.MAX_VALUE);}
  HBox edits=new HBox(8,back,clear);HBox.setHgrow(back,Priority.ALWAYS);HBox.setHgrow(clear,Priority.ALWAYS);
  HBox typingActions=new HBox(8,shift,space);typingActions.visibleProperty().bind(shift.visibleProperty().or(space.visibleProperty()));typingActions.managedProperty().bind(typingActions.visibleProperty());
  getChildren().addAll(targetName,preview,modes,keys,tones,typingActions,edits);
  render();updateAvailability();
 }
 public void install(Scene scene){
  owner=scene;scene.focusOwnerProperty().addListener((o,a,b)->{if(b instanceof TextInputControl field&&field.isEditable())select(field);});
  scene.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED,event->{for(Node node=event.getTarget() instanceof Node n?n:null;node!=null;node=node.getParent())if(node instanceof TextInputControl field&&field.isEditable()){select(field);break;}});
 }
 public void select(TextInputControl field){
  if(field.isDisabled()||!field.isEditable())return;
  if(target!=field){if(target!=null){target.textProperty().removeListener(textListener);target.disabledProperty().removeListener(disabledListener);}target=field;target.textProperty().addListener(textListener);target.disabledProperty().addListener(disabledListener);}
  String label=field.getAccessibleText();targetName.setText(label==null||label.isBlank()?field.getPromptText():label);
  setMode(numeric()?"123":target instanceof PasswordField?"#@":"ABC");updatePreview();
 }
 public void clearTarget(){if(target!=null){target.textProperty().removeListener(textListener);target.disabledProperty().removeListener(disabledListener);}target=null;targetName.setText("Chọn một ô để nhập");preview.setText("—");updateAvailability();}
 private boolean numeric(){return target!=null&&Boolean.TRUE.equals(target.getProperties().get("touch-numeric"));}
 private boolean editable(){if(target==null||target.isDisabled()||!target.isEditable()||target.getScene()!=owner)return false;for(Node node=target;node!=null;node=node.getParent())if(!node.isVisible())return false;return true;}
 private void setMode(String value){mode=numeric()?"123":value;numbers.setSelected(mode.equals("123"));letters.setSelected(mode.equals("ABC"));symbols.setSelected(mode.equals("#@"));render();}
 private Button key(String label,Runnable action){Button button=new Button(label);button.setFocusTraversable(false);button.getStyleClass().add("touch-key");button.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);button.setOnAction(e->action.run());inputKeys.add(button);return button;}
 private void render(){
  if(rebuilding)return;rebuilding=true;
  try{
   keys.getChildren().clear();keys.getColumnConstraints().clear();inputKeys.removeIf(button->!tones.getChildren().contains(button));
   String[] values=mode.equals("123")?new String[]{"1","2","3","4","5","6","7","8","9","00","0","⌫"}:mode.equals("ABC")?"Q W E R T Y U I O P A S D F G H J K L Z X C V B N M Ă Â Đ Ê Ô Ơ Ư".split(" "):"1 2 3 4 5 6 7 8 9 0 @ # $ % & * ( ) _ - + = ! ? . , / : ; \\ ' \"".split(" ");
   int count=mode.equals("123")?3:6;for(int i=0;i<count;i++){ColumnConstraints column=new ColumnConstraints();column.setPercentWidth(100.0/count);column.setHgrow(Priority.ALWAYS);keys.getColumnConstraints().add(column);}
   for(int i=0;i<values.length;i++){String value=values[i];if(mode.equals("ABC")&&!uppercase)value=value.toLowerCase(Locale.forLanguageTag("vi"));final String typed=value;Button button=key(value,()->{if(typed.equals("⌫"))backspace();else insert(typed);});button.setId(mode.equals("123")?"keyboard-key-"+(value.equals("⌫")?"back":value):"keyboard-char-"+i);if(!mode.equals("123"))button.getStyleClass().add("letter-key");keys.add(button,i%count,i/count);}
   boolean alphabet=mode.equals("ABC");tones.setVisible(alphabet);tones.setManaged(alphabet);shift.setVisible(alphabet);shift.setManaged(alphabet);space.setVisible(!mode.equals("123"));space.setManaged(!mode.equals("123"));shift.setText(uppercase?"Chữ thường":"Chữ hoa");
  }finally{rebuilding=false;}
  updateAvailability();
 }
 private void updateAvailability(){boolean disabled=!editable();keys.setDisable(disabled);tones.setDisable(disabled);back.setDisable(disabled);clear.setDisable(disabled);shift.setDisable(disabled);space.setDisable(disabled);letters.setDisable(numeric());symbols.setDisable(numeric());if(target==null)hint.setText("Chạm ô PIN hoặc số tiền để bắt đầu.");else if(disabled)hint.setText("Ô này hiện chưa sẵn sàng.");else hint.setText(numeric()?"Bấm các phím số để nhập.":"Dùng ABC, 123 hoặc #@; có hỗ trợ dấu tiếng Việt.");}
 private void updatePreview(){if(target==null)return;preview.setText(target.getText().isEmpty()?"—":target instanceof PasswordField?"●".repeat(target.getLength()):target.getText());updateAvailability();}
 private void insert(String text){if(!editable()||(numeric()&&!text.matches("[0-9]+")))return;target.replaceSelection(text);target.requestFocus();}
 private void backspace(){if(!editable())return;if(target.getSelection().getLength()>0)target.replaceSelection("");else if(target.getCaretPosition()>0)target.deletePreviousChar();target.requestFocus();}
 private void accent(int tone){
  if(!editable()||numeric()||target.getCaretPosition()==0)return;
  int end=target.getCaretPosition(),start=target.getText().offsetByCodePoints(end,-1);String previous=target.getText().substring(start,end);
  String base=Normalizer.normalize(previous,Normalizer.Form.NFD);if(!base.matches("(?iu)[aeiouy].*"))return;
  StringBuilder marked=new StringBuilder();base.codePoints().filter(c->c!=0x300&&c!=0x301&&c!=0x303&&c!=0x309&&c!=0x323).forEach(marked::appendCodePoint);marked.appendCodePoint(tone);
  target.replaceText(start,end,Normalizer.normalize(marked,Normalizer.Form.NFC));target.requestFocus();
 }
}
