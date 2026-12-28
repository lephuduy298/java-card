package vn.transport.desktop.ui;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.time.*;
import java.time.format.*;
import java.util.function.Consumer;

/** Shared presentation helpers for the service terminal. */
public final class ServiceUi {
 public enum NoticeKind { INFO, SUCCESS, ERROR, BUSY }
 private ServiceUi(){}
 public static Label text(String value,String style){Label label=new Label(value);label.getStyleClass().add(style);label.setWrapText(true);return label;}
 public static VBox heading(String eyebrow,String title,String subtitle){return new VBox(text(title,"page-title"));}
 public static VBox card(String title,Node... children){VBox box=new VBox(14);box.getStyleClass().add("service-card");if(!title.isBlank())box.getChildren().add(text(title,"section-title"));box.getChildren().addAll(children);box.setMaxWidth(Double.MAX_VALUE);return box;}
 public static VBox field(String title,Node control){if(control instanceof Control c)c.setAccessibleText(title);if(control instanceof Region r)r.setMaxWidth(Double.MAX_VALUE);return new VBox(7,text(title,"field-label"),control);}
 public static FlowPane actions(Node... nodes){FlowPane row=new FlowPane(10,10,nodes);row.setAlignment(Pos.CENTER_LEFT);return row;}
 public static Button primary(Button button){button.getStyleClass().add("primary-button");return button;}
 public static Button full(Button button){button.setMaxWidth(Double.MAX_VALUE);button.setWrapText(true);return button;}
 public static TitledPane details(String title,Node content){TitledPane pane=new TitledPane(title,content);pane.setExpanded(false);pane.setAnimated(false);pane.getStyleClass().add("details-pane");return pane;}
 public static GridPane columns(Node first,Node second){
  GridPane grid=new GridPane();grid.setHgap(16);grid.setVgap(16);
  ColumnConstraints left=new ColumnConstraints(),right=new ColumnConstraints();grid.getColumnConstraints().addAll(left,right);
  grid.add(first,0,0);grid.add(second,1,0);GridPane.setHgrow(first,Priority.ALWAYS);GridPane.setHgrow(second,Priority.ALWAYS);
  Consumer<Number> resize=width->{boolean stack=width.doubleValue()<620;left.setPercentWidth(stack?100:50);right.setPercentWidth(stack?0:50);GridPane.setColumnIndex(second,stack?0:1);GridPane.setRowIndex(second,stack?1:0);};
  grid.widthProperty().addListener((o,a,b)->resize.accept(b));resize.accept(800);return grid;
 }
 public static void pin(PasswordField field,String label){numeric(field,label,6);field.getStyleClass().add("pin-input");field.setPromptText("6 chữ số");}
 public static void numeric(TextInputControl field,String label,int max){
  field.setAccessibleText(label);field.getProperties().put("touch-numeric",true);field.getProperties().put("touch-limit",max);
  field.setTextFormatter(new TextFormatter<String>(change->change.getControlNewText().matches("[0-9]{0,"+max+"}")?change:null));
 }
 public static void textInput(TextInputControl field,String label){field.setAccessibleText(label);}
 public static void theme(Scene scene){var url=ServiceUi.class.getResource("/vn/transport/desktop/ui/service-counter.css");if(url!=null)scene.getStylesheets().add(url.toExternalForm());}
 public static <T> FlowPane choices(ComboBox<T> source,java.util.function.Function<T,String> title){
  FlowPane row=new FlowPane(10,10);ToggleGroup group=new ToggleGroup();
  Runnable build=()->{row.getChildren().clear();group.getToggles().clear();for(T value:source.getItems()){
   ToggleButton choice=new ToggleButton(title.apply(value));choice.getStyleClass().add("choice-button");choice.setToggleGroup(group);choice.setUserData(value);choice.setId(source.getId()+"-choice-"+value);choice.setWrapText(true);choice.setSelected(java.util.Objects.equals(source.getValue(),value));
   choice.setOnAction(e->{source.setValue(value);choice.setSelected(true);});row.getChildren().add(choice);
  }};
  source.valueProperty().addListener((o,a,b)->{for(var toggle:group.getToggles())toggle.setSelected(java.util.Objects.equals(toggle.getUserData(),b));});
  source.getItems().addListener((javafx.collections.ListChangeListener<T>)change->build.run());build.run();return row;
 }
 public static void hidden(Node node){node.setVisible(false);node.setManaged(false);}
 public static void notice(Label label,NoticeKind kind){
  if(!label.getStyleClass().contains("notice"))label.getStyleClass().add("notice");label.setWrapText(true);label.setMaxWidth(Double.MAX_VALUE);
  for(NoticeKind value:NoticeKind.values())label.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("notice-"+value.name().toLowerCase(java.util.Locale.ROOT)),value==kind);
 }
 public static void result(Label label,String text,NoticeKind kind){notice(label,kind);label.setText(text);}
 public static void feedback(Label label){notice(label,NoticeKind.INFO);label.visibleProperty().bind(label.textProperty().isNotEmpty());label.managedProperty().bind(label.visibleProperty());}
 public static HBox date(DatePicker picker,String label){
  picker.setEditable(false);picker.setAccessibleText(label);picker.setMaxWidth(Double.MAX_VALUE);
  picker.setConverter(new javafx.util.StringConverter<LocalDate>(){
   final DateTimeFormatter formatter=DateTimeFormatter.ofPattern("dd/MM/uuuu");
   public String toString(LocalDate value){return value==null?"":formatter.format(value);}
   public LocalDate fromString(String value){return value==null||value.isBlank()?null:LocalDate.parse(value,formatter);}
  });
  Button choose=new Button("Chọn ngày");choose.setId(picker.getId()+"-choose-date");choose.getStyleClass().add("secondary-button");choose.setOnAction(e->chooseDate(picker,label));
  HBox box=new HBox(8,picker,choose);HBox.setHgrow(picker,Priority.ALWAYS);return box;
 }
 private static void chooseDate(DatePicker picker,String label){
  Dialog<LocalDate> dialog=new Dialog<>();dialog.setTitle(label);if(picker.getScene()!=null)dialog.initOwner(picker.getScene().getWindow());
  dialog.getDialogPane().getButtonTypes().add(new ButtonType("Hủy",ButtonBar.ButtonData.CANCEL_CLOSE));dialog.getDialogPane().getStyleClass().add("date-dialog");
  var css=ServiceUi.class.getResource("/vn/transport/desktop/ui/service-counter.css");if(css!=null)dialog.getDialogPane().getStylesheets().add(css.toExternalForm());
  LocalDate initial=picker.getValue()==null?LocalDate.now():picker.getValue();
  ComboBox<Integer> month=new ComboBox<>(),year=new ComboBox<>();month.setId("touch-calendar-month");year.setId("touch-calendar-year");for(int m=1;m<=12;m++)month.getItems().add(m);for(int y=1900;y<=2099;y++)year.getItems().add(y);
  month.setValue(initial.getMonthValue());year.setValue(initial.getYear());month.setPrefWidth(150);year.setPrefWidth(150);
  GridPane days=new GridPane();days.setHgap(6);days.setVgap(6);
  Runnable render=()->{days.getChildren().clear();String[] names={"T2","T3","T4","T5","T6","T7","CN"};
   for(int i=0;i<7;i++)days.add(text(names[i],"muted"),i,0);
   YearMonth selected=YearMonth.of(year.getValue(),month.getValue());int offset=selected.atDay(1).getDayOfWeek().getValue()-1;
   for(int day=1;day<=selected.lengthOfMonth();day++){LocalDate value=selected.atDay(day);Button button=new Button(Integer.toString(day));button.setId("touch-calendar-day-"+day);button.setMinSize(48,44);if(value.equals(picker.getValue()))button.getStyleClass().add("primary-button");Object allowed=picker.getProperties().get("allowed-date");if(allowed instanceof java.util.function.Predicate<?>){@SuppressWarnings("unchecked")var predicate=(java.util.function.Predicate<LocalDate>)allowed;button.setDisable(!predicate.test(value));}button.setOnAction(e->{dialog.setResult(value);dialog.close();});int cell=offset+day-1;days.add(button,cell%7,1+cell/7);}
  };
  month.setOnAction(e->render.run());year.setOnAction(e->render.run());render.run();
  VBox content=new VBox(16,text(label,"section-title"),new HBox(12,field("Tháng",month),field("Năm",year)),days);content.setStyle("-fx-padding: 20;");
  dialog.getDialogPane().setContent(content);dialog.setOnHidden(event->{if(dialog.getResult()!=null)picker.setValue(dialog.getResult());});dialog.show();
 }
}
