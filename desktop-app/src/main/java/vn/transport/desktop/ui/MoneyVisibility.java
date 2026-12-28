package vn.transport.desktop.ui;

import java.util.*;
import java.util.regex.Pattern;
import javafx.beans.property.*;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.shape.SVGPath;

/** Explicit reveal control for wallet balances, including their accessibility text. */
final class MoneyVisibility {
 static final String MASK="***";
 private static final Pattern MONEY=Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])\\d[\\d.,\\u00a0\\u202f ]*(?:đồng|₫|đ)(?![\\p{L}])|miễn phí");
 private static final Pattern BALANCE_MENTION=Pattern.compile("(?iu)(số dư(?: ví| hiện tại| trên thẻ)?\\s*:?\\s*)(\\d[\\d.,\\u00a0\\u202f ]*(?:đồng|₫|đ))(?![\\p{L}])");
 private final ToggleButton eye=new ToggleButton();
 private final Map<StringProperty,String> values=new WeakHashMap<>();
 private final Set<StringProperty> mentionsOnly=Collections.newSetFromMap(new WeakHashMap<>());
 private final BooleanProperty hasMoney=new SimpleBooleanProperty();
 private boolean rendering;
 MoneyVisibility(String id,String description){
  eye.setId(id);eye.getStyleClass().add("balance-visibility-button");eye.setFocusTraversable(false);
  SVGPath shape=new SVGPath(),slash=new SVGPath();shape.setContent("M1 9 C5 2 13 2 17 9 C13 16 5 16 1 9 Z M12 9 A3 3 0 1 1 6 9 A3 3 0 1 1 12 9");slash.setContent("M2 2 L16 16");shape.getStyleClass().add("balance-eye-shape");slash.getStyleClass().add("balance-eye-shape");slash.visibleProperty().bind(eye.selectedProperty().not());Group icon=new Group(shape,slash);icon.setMouseTransparent(true);eye.setGraphic(icon);
  eye.selectedProperty().addListener((o,a,b)->{renderAll();String action=(b?"Ẩn ":"Hiện ")+description;eye.setAccessibleText(action);eye.setTooltip(new Tooltip(action));});
  eye.setAccessibleText("Hiện "+description);eye.setTooltip(new Tooltip("Hiện "+description));eye.visibleProperty().bind(hasMoney);eye.managedProperty().bind(eye.visibleProperty());
 }
 static String mask(String text){return text==null?null:MONEY.matcher(text).replaceAll(MASK);}
 boolean revealed(){return eye.isSelected();}
 void hide(){eye.setSelected(false);}
 HBox heading(String title){HBox row=new HBox(6,ServiceUi.text(title,"section-title"),eye);row.setAlignment(Pos.CENTER_LEFT);return row;}
 void watch(Labeled target){watch(target.textProperty());target.accessibleTextProperty().bind(target.textProperty());}
 void watchBalanceMentions(Labeled target){mentionsOnly.add(target.textProperty());watch(target);}
 private void watch(StringProperty target){
  if(values.containsKey(target))return;values.put(target,target.get());
  target.addListener((o,a,b)->{if(!rendering){values.put(target,b);render(target);updateAvailability();}});render(target);updateAvailability();
 }
 private String masked(StringProperty target,String raw){return mentionsOnly.contains(target)?raw==null?null:BALANCE_MENTION.matcher(raw).replaceAll("$1"+MASK):mask(raw);}
 private void render(StringProperty target){boolean previous=rendering;rendering=true;try{String raw=values.get(target);target.set(revealed()?raw:masked(target,raw));}finally{rendering=previous;}}
 private void renderAll(){for(var target:new ArrayList<>(values.keySet()))render(target);}
 private void updateAvailability(){hasMoney.set(values.entrySet().stream().anyMatch(value->!Objects.equals(value.getValue(),masked(value.getKey(),value.getValue()))));}
}
