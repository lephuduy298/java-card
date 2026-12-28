package vn.transport.desktop.ui;

import javafx.application.*;
import javafx.concurrent.Task;
import javafx.geometry.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import vn.transport.desktop.application.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.PcscTransport;
import vn.transport.desktop.model.*;
import static vn.transport.desktop.ui.ServiceUi.NoticeKind.*;

public final class TransportApp extends Application implements BackgroundRunner {
 private final CardClient client;private final int bridgePort;private final String bridgeBackend;private final Path bridgeCredential,bridgeJournal;
 public TransportApp(){this(new CardClient(new vn.transport.desktop.card.transport.NativeSimulatorTransport()),Integer.getInteger("transport.bridge.port",18768),System.getProperty("transport.backend","http://127.0.0.1:8080"),configuredCredential(),DesktopPaths.root().resolve(".local/normal-run/issuance.sqlite"));}
 private static Path configuredCredential(){String file=System.getProperty("transport.credential");return file==null||file.isBlank()?null:Path.of(file);}
 public TransportApp(CardClient client,int port,String backend,Path credential,Path journal){this.client=client;bridgePort=port;bridgeBackend=backend;bridgeCredential=credential;bridgeJournal=journal;}
 private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"card-queue");t.setDaemon(true);return t;});
 private final CardTaskQueue cardQueue=new CardTaskQueue(worker);
 private final CustomerCardSession customer=new CustomerCardSession();
 private final CustomerCardSession firstUse=new CustomerCardSession();
 private final CardPinStatusReporter pinStatusReporter=new CardPinStatusReporter();
 private final TouchKeyboard keyboard=new TouchKeyboard();
 private final ToggleButton keyboardToggle=new ToggleButton("Bàn phím"),readerToggle=new ToggleButton("Đầu đọc");
 private vn.transport.desktop.bridge.LocalBridgeRuntime bridgeRuntime;private DeviceSessionPane deviceSession;
 private final List<DeviceSessionPane> deviceSessions=new ArrayList<>();
 private final Map<DeviceSessionPane,DeviceSessionPane.Session> sessions=new LinkedHashMap<>();
 private DeviceSessionPane.Session counterDevice,busDevice,metroDevice;
 private vn.transport.desktop.persistence.IssuanceJournal sharedJournal;
 private final Label bridgeStatus=new Label(),activity=new Label(),status=new Label("Chưa kết nối thẻ"),message=new Label(),pinFeedback=new Label(),profile=new Label();
 private final Label welcomeTitle=ServiceUi.text("Nhập PIN","page-title"),welcomeText=ServiceUi.text("Nhập PIN 6 số để sử dụng dịch vụ.","muted");
 private final Button retryBridge=new Button("Thử lại"),refresh=new Button("Tìm lại"),connect=new Button("Kết nối"),verify=new Button("Tiếp tục"),end=new Button("Kết thúc"),disconnect=new Button("Ngắt kết nối");
 private final ComboBox<String> readers=new ComboBox<>();private final PasswordField pin=new PasswordField();
 private final PasswordField firstNewPin=new PasswordField(),firstRepeatPin=new PasswordField();
 private final Button firstChange=new Button("Đổi PIN và tiếp tục");private final Label firstPinFeedback=new Label();private VBox firstUseForm;
 private AccountEnrollmentPane accountPane;private MaintenancePane maintenancePane;private WalletPane walletPane;private TravelPane travelPane,busPane,metroPane;
 private TabPane roles,counterTabs;private Tab counter,bus,metro;private VBox welcome,counterAccess,counterMenu,counterServicePage;private ScrollPane keyboardColumn;
 private String observedCardHandle;private boolean busy,polling,customerUiOpen,counterServiceSelected,firstUseUiOpen,openingCounterService;private volatile boolean closing;private CardStatus lastStatus;
 private record CustomerView(String handle,CardStatus status,boolean pinChangeRequired){}
 private record CardObservation(CardStatus status,String handle){}

 @Override public void start(Stage stage){
  pin.setId("card-pin");readers.setId("card-reader");connect.setId("connect-card");verify.setId("start-customer-session");end.setId("end-customer-session");disconnect.setId("disconnect-card");status.setId("card-status");
  ServiceUi.pin(pin,"PIN thẻ");for(Label label:List.of(message,profile,activity)){label.setWrapText(true);collapseWhenEmpty(label);}
  cardQueue.onChange(owner->Platform.runLater(()->{if(closing)return;if("WEB".equals(owner))clearCardViews();activity.setText(owner!=null&&owner.startsWith("WEB")?"Website đang sử dụng đầu đọc.":"");controls();}));
  readers.setMaxWidth(Double.MAX_VALUE);readers.setMinWidth(0);readers.setAccessibleText("Đầu đọc thẻ");
  ServiceUi.full(verify);ServiceUi.primary(verify);
  HBox connectionActions=new HBox(8,refresh,connect);HBox.setHgrow(refresh,Priority.ALWAYS);HBox.setHgrow(connect,Priority.ALWAYS);
  status.getStyleClass().add("status-badge");status.setWrapText(true);message.setId("customer-message");pinFeedback.setId("pin-feedback");ServiceUi.notice(message,INFO);ServiceUi.notice(pinFeedback,INFO);ServiceUi.notice(activity,BUSY);ServiceUi.notice(bridgeStatus,ERROR);
  pin.setMaxWidth(Double.MAX_VALUE);pin.setOnAction(e->{if(!verify.isDisabled())verify.fire();});
  counterAccess=new VBox(12,pin,pinFeedback,verify);counterAccess.setId("counter-access");
  HBox readerControls=new HBox(10,new Label("Đầu đọc"),readers,connectionActions,disconnect);readerControls.setAlignment(Pos.CENTER_LEFT);HBox.setHgrow(readers,Priority.ALWAYS);
  refresh.setOnAction(e->refreshReaders());readers.setOnAction(e->{if(customer.active()||firstUse.active())clearCardViews();controls();});
  connect.setOnAction(e->{String reader=readers.getValue();clearCardViews();run(()->client.connect(reader),this::showStatus);});
  verify.setOnAction(e->{char[] input=pin.getText().toCharArray();pin.clear();clearProfile();if(!start(()->openCustomer(input),this::presentCustomer))Arrays.fill(input,'\0');});
  end.setOnAction(e->{clearCardViews();run(()->{client.endSession();return client.getStatus();},s->{showStatus(s);showMessage("Đã kết thúc. Mời khách tiếp theo đưa thẻ vào.",SUCCESS);});});
  disconnect.setOnAction(e->{clearCardViews();run(()->{client.disconnect();return "Đã ngắt kết nối thẻ.";},text->showMessage(text,INFO));});

  BackgroundRunner customerRunner=new BackgroundRunner(){public <T>void run(Callable<T> action,Consumer<T> done){runCustomer(action,done);}};
  accountPane=new AccountEnrollmentPane(client,customerRunner,customer,()->end.fire());maintenancePane=new MaintenancePane(client,customerRunner);walletPane=new WalletPane(client,customerRunner);
  maintenancePane.useCustomer(customer,()->{clearCardViews();showMessage("Đã đổi PIN. Nhập PIN mới để tiếp tục sử dụng.",SUCCESS);});
  walletPane.useCustomer(customer);
  travelPane=new TravelPane(client,customerRunner,"QUAY_DICH_VU");busPane=new TravelPane(client,this,"TRAM_XE_BUYT");metroPane=new TravelPane(client,this,"TRAM_TAU_DIEN");
  travelPane.useCustomer(customer);
  counterTabs=new TabPane(tab("Thông tin & PIN",maintenancePane),tab("Ví & nạp tiền",walletPane),tab("Vé tháng",travelPane),tab("Tài khoản ứng dụng",accountPane));counterTabs.setId("counter-tabs");counterTabs.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{
   keyboard.clearTarget();maintenancePane.clearPinChange();if(a!=b)accountPane.clearSecrets();
   if(!openingCounterService&&counterServiceSelected&&customerUiOpen&&customer.active()&&roles!=null&&roles.getSelectionModel().getSelectedItem()==counter&&!busy)refreshCounterTab();
  });
  Button information=serviceChoice("Thông tin thẻ","counter-information",()->openCounterService(0,maintenancePane::readCustomerCard));
  Button topUp=serviceChoice("Nạp tiền","counter-top-up",()->openCounterService(1,walletPane::readCustomerCard));
  Button buyPass=serviceChoice("Mua vé tháng","counter-buy-pass",()->openCounterService(2,travelPane::readCustomerCard));
  Button accountChoice=serviceChoice("Cấp tài khoản ứng dụng","counter-enroll-account",()->openCounterService(3,accountPane::readCard));
  Button changePin=serviceChoice("Đổi mã PIN","counter-change-pin",()->openCounterService(0,maintenancePane::showPinChange));
  GridPane serviceChoices=new GridPane();serviceChoices.setHgap(12);serviceChoices.setVgap(12);for(int i=0;i<2;i++){ColumnConstraints column=new ColumnConstraints();column.setPercentWidth(50);serviceChoices.getColumnConstraints().add(column);}serviceChoices.addRow(0,information,topUp);serviceChoices.addRow(1,buyPass,changePin);serviceChoices.add(accountChoice,0,2,2,1);
  counterMenu=ServiceUi.card("",ServiceUi.heading("","Chọn dịch vụ",""),serviceChoices);counterMenu.setId("counter-menu");counterMenu.setMaxWidth(560);counterMenu.setMaxHeight(380);
  Button allServices=new Button("← Dịch vụ");allServices.setId("counter-all-services");allServices.setOnAction(e->{counterServiceSelected=false;keyboard.clearTarget();keyboardToggle.setSelected(false);maintenancePane.clearPinChange();accountPane.clearSecrets();hideMoney();controls();});
  counterServicePage=new VBox(8,allServices,counterTabs);counterServicePage.setId("counter-service-page");VBox.setVgrow(counterTabs,Priority.ALWAYS);
  welcome=ServiceUi.card("",welcomeTitle,welcomeText,counterAccess);
  welcome.setId("customer-welcome");welcome.setMaxWidth(380);welcome.setMaxHeight(Region.USE_PREF_SIZE);
  ServiceUi.pin(firstNewPin,"PIN mới");ServiceUi.pin(firstRepeatPin,"Nhập lại PIN mới");firstNewPin.setId("first-new-pin");firstRepeatPin.setId("first-repeat-pin");firstChange.setId("first-change-pin");firstPinFeedback.setId("first-pin-feedback");
  ServiceUi.primary(firstChange);ServiceUi.full(firstChange);firstChange.setOnAction(e->changeInitialPin());firstRepeatPin.setOnAction(e->{if(!firstChange.isDisabled())firstChange.fire();});
  firstNewPin.textProperty().addListener((o,a,b)->controls());firstRepeatPin.textProperty().addListener((o,a,b)->controls());
  firstUseForm=ServiceUi.card("",ServiceUi.text("Đổi PIN lần đầu","page-title"),ServiceUi.text("Đặt PIN mới gồm 6 chữ số, khác 111111, để bắt đầu sử dụng thẻ.","muted"),ServiceUi.field("PIN mới",firstNewPin),ServiceUi.field("Nhập lại PIN mới",firstRepeatPin),firstPinFeedback,firstChange);
  firstUseForm.setId("first-use-pin-change");firstUseForm.setMaxWidth(420);firstUseForm.setMaxHeight(Region.USE_PREF_SIZE);
  StackPane counterWorkspace=new StackPane(counterServicePage,counterMenu,welcome,firstUseForm);counterWorkspace.setId("counter-workspace");
  counter=new Tab("Quầy dịch vụ",counterWorkspace);counter.setClosable(false);bus=tab("Trạm xe buýt",busPane);metro=tab("Trạm tàu điện",metroPane);
  roles=new TabPane(counter,bus,metro);roles.setId("role-tabs");roles.setMinWidth(0);roles.getStyleClass().add("workspace");
  Runnable openTopUp=()->{if(busy)return;roles.getSelectionModel().select(counter);openCounterService(1,walletPane::readCustomerCard);};
  for(TravelPane pane:new TravelPane[]{travelPane,busPane,metroPane})pane.onTopUp(openTopUp);
  roles.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{
   keyboard.clearTarget();pin.clear();maintenancePane.clearPinChange();accountPane.clearSecrets();hideMoney();busPane.clearSecrets();metroPane.clearSecrets();
   if(b==counter)counterServiceSelected=false;keyboardToggle.setSelected(false);message.setText("");controls();if(lastStatus!=null)showStatus(lastStatus);
  });
  HBox.setHgrow(roles,Priority.ALWAYS);
  var atCounterNotice=roles.getSelectionModel().selectedItemProperty().isEqualTo(counter);
  var inlineNotice=welcome.visibleProperty().or(firstUseForm.visibleProperty()).and(atCounterNotice);
  pinFeedback.textProperty().bind(message.textProperty());pinFeedback.visibleProperty().bind(welcome.visibleProperty().and(atCounterNotice).and(message.textProperty().isNotEmpty()));pinFeedback.managedProperty().bind(pinFeedback.visibleProperty());
  ServiceUi.notice(firstPinFeedback,INFO);firstPinFeedback.textProperty().bind(message.textProperty());firstPinFeedback.visibleProperty().bind(firstUseForm.visibleProperty().and(message.textProperty().isNotEmpty()));firstPinFeedback.managedProperty().bind(firstPinFeedback.visibleProperty());
  message.visibleProperty().bind(inlineNotice.not().and(message.textProperty().isNotEmpty()));

  Path root=DesktopPaths.root(),credential=bridgeCredential==null?root.resolve(".local/terminal-credentials.properties"):bridgeCredential,journal=bridgeJournal==null?root.resolve(".local/issuance-journal.sqlite"):bridgeJournal;
  deviceSession=addDevice(credential,journal,"device-session");
  DeviceSessionPane busSession=addDevice(Path.of(System.getProperty("transport.bus.credential",credential.resolveSibling("bus-terminal-credentials.properties").toString())),journal,"bus-device-session");
  DeviceSessionPane metroSession=addDevice(Path.of(System.getProperty("transport.metro.credential",credential.resolveSibling("metro-terminal-credentials.properties").toString())),journal,"metro-device-session");
  VBox readerOptions=new VBox(8,readerControls,deviceSession,busSession,metroSession);readerOptions.setId("reader-options");readerOptions.getStyleClass().add("reader-options");readerOptions.visibleProperty().bind(readerToggle.selectedProperty());readerOptions.managedProperty().bind(readerOptions.visibleProperty());
  bridgeRuntime=new vn.transport.desktop.bridge.LocalBridgeRuntime(bridgePort,bridgeBackend,credential,journal,client,cardQueue);
  bridgeStatus.setId("web-connection-status");activity.setId("card-task-status");retryBridge.setId("retry-web-connection");retryBridge.setOnAction(e->startBridge());
  keyboardToggle.setId("toggle-keyboard");readerToggle.setId("toggle-reader-options");keyboardToggle.selectedProperty().addListener((o,a,b)->controls());
  Region space=new Region();HBox.setHgrow(space,Priority.ALWAYS);HBox header=new HBox(10,ServiceUi.text("Thẻ giao thông","app-title"),space,status,readerToggle,keyboardToggle,end);header.setAlignment(Pos.CENTER_LEFT);header.getStyleClass().add("app-toolbar");
  HBox bridgeNotice=new HBox(8,bridgeStatus,retryBridge);bridgeNotice.visibleProperty().bind(bridgeStatus.textProperty().isNotEmpty());bridgeNotice.managedProperty().bind(bridgeNotice.visibleProperty());
  VBox workspace=new VBox(10,bridgeNotice,activity,message,roles);workspace.setMinWidth(0);workspace.setId("main-workspace");VBox.setVgrow(roles,Priority.ALWAYS);HBox.setHgrow(workspace,Priority.ALWAYS);
  keyboardColumn=column(keyboard,280);HBox body=new HBox(12,workspace,keyboardColumn);body.getStyleClass().add("service-body");
  BorderPane layout=new BorderPane(body);layout.setTop(new VBox(header,readerOptions));
  var screen=javafx.stage.Screen.getPrimary().getVisualBounds();double width=Math.min(1040,screen.getWidth()-40),height=Math.min(720,screen.getHeight()-80);
  Scene scene=new Scene(layout,width,height);ServiceUi.theme(scene);keyboard.install(scene);
  scene.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED,e->{if(roles.getSelectionModel().getSelectedItem()==counter){customer.touch();firstUse.touch();}});scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED,e->{if(roles.getSelectionModel().getSelectedItem()==counter){customer.touch();firstUse.touch();}});
  pin.textProperty().addListener((o,a,b)->controls());
  stage.setTitle("Thẻ giao thông");stage.setMinWidth(Math.min(860,width));stage.setMinHeight(Math.min(600,height));stage.setScene(scene);
  stage.setOnCloseRequest(e->{if(busy||cardQueue.isBusy()){e.consume();showMessage("Đang xử lý thẻ. Chờ hoàn tất trước khi đóng ứng dụng.",BUSY);}});
  stage.show();startBridge();deviceSessions.forEach(DeviceSessionPane::start);refreshReaders();controls();
  worker.scheduleWithFixedDelay(()->Platform.runLater(this::pollStatus),2,2,TimeUnit.SECONDS);
 }
 private ScrollPane column(javafx.scene.Node content,double width){ScrollPane pane=new ScrollPane(content);pane.setFitToWidth(true);pane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);pane.setMinWidth(width);pane.setPrefWidth(width);pane.setMaxWidth(width);return pane;}
 private Button serviceChoice(String title,String id,Runnable action){Button button=new Button(title);button.setId(id);button.getStyleClass().add("service-choice");button.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);button.setWrapText(true);button.setOnAction(e->action.run());return button;}
 private void showMessage(String text,ServiceUi.NoticeKind kind){ServiceUi.notice(pinFeedback,kind);ServiceUi.notice(firstPinFeedback,kind);ServiceUi.result(message,text,kind);}
 private void openCounterService(int index,Runnable load){
  if(accountPane!=null)accountPane.clearSecrets();
  if(!customerUiOpen||!customer.active()){controls();showMessage("Nhập PIN để mở dịch vụ tại quầy.",INFO);return;}
  hideMoney();
  counterServiceSelected=true;openingCounterService=true;
  try{counterTabs.getSelectionModel().select(index);}finally{openingCounterService=false;}
  keyboard.clearTarget();controls();load.run();
 }
 private void refreshCounterTab(){
  hideMoney();controls();
  switch(counterTabs.getSelectionModel().getSelectedIndex()){
   case 0->maintenancePane.readCustomerCard();
   case 1->walletPane.readCustomerCard();
   case 2->travelPane.readCustomerCard();
   case 3->accountPane.readCard();
   default->{}
  }
 }
 private DeviceSessionPane addDevice(Path credential,Path journal,String id){
  DeviceSessionPane pane=new DeviceSessionPane(this,bridgeBackend,credential,journal);pane.setId(id);deviceSessions.add(pane);
  pane.useJournal(()->journalFor(journal));
  pane.onSession(session->{if(session==null)sessions.remove(pane);else sessions.put(pane,session);configureServices();});return pane;
 }
 private synchronized vn.transport.desktop.persistence.IssuanceJournal journalFor(Path path)throws Exception{
  if(closing)throw new CancellationException();if(sharedJournal==null){var opened=new vn.transport.desktop.persistence.IssuanceJournal(path);try{opened.retireUnwrittenWebIssuance();sharedJournal=opened;}catch(Exception error){opened.close();throw error;}}return sharedJournal;
 }
 private DeviceSessionPane.Session sessionFor(String role){return sessions.values().stream().filter(s->s.role().equals(role)).findFirst().orElse(null);}
 private void configureServices(){
  var quay=sessionFor("QUAY_DICH_VU");var busSession=sessionFor("TRAM_XE_BUYT");var metroSession=sessionFor("TRAM_TAU_DIEN");
  if(counterDevice!=quay){clearCardViews();counterDevice=quay;accountPane.session(quay==null?null:quay.backend());
   maintenancePane.session(quay==null?null:quay.backend(),quay==null?null:quay.journal());walletPane.session(quay==null?null:quay.backend(),quay==null?null:quay.journal());
   travelPane.session(quay==null?null:quay.backend(),quay==null?null:quay.journal(),"QUAY_DICH_VU");
  }
  if(busDevice!=busSession){busDevice=busSession;busPane.session(busSession==null?null:busSession.backend(),busSession==null?null:busSession.journal(),"TRAM_XE_BUYT");}
  if(metroDevice!=metroSession){metroDevice=metroSession;metroPane.session(metroSession==null?null:metroSession.backend(),metroSession==null?null:metroSession.journal(),"TRAM_TAU_DIEN");}controls();
 }
 private CustomerView openCustomer(char[] input)throws Exception{
  try{
   MaintenanceService.pin(input);CardStatus cardStatus=client.getStatus();if(cardStatus.lifecycle()!=1)throw new IllegalStateException("Thẻ chưa sẵn sàng hoặc đã bị khóa.");
   String handle=client.identity().cardHandle();client.verifyPin(input.clone());
   if(!handle.equals(client.identity().cardHandle()))throw new IllegalStateException("Thẻ đã thay đổi. Vui lòng thử lại.");
   var device=counterDevice;var pending=device.journal().pending();
   if(pending!=null&&pending.state().equals("WRITE_STARTED")&&pending.digest().startsWith("MAINT:")&&pending.server().equals(device.backend().base())&&pending.actor().equals(device.backend().actor())&&(pending.terminalId()==null||pending.terminalId().equals(device.backend().terminalId()))){
    var operation=device.backend().operation(pending.requestId());
    if(operation.kind().equals("PIN")&&operation.cardHandle().equals(handle))new MaintenanceService(client,device.backend(),device.journal()).recover(input.clone());
   }
   boolean required=device.backend().requiresPinChange(handle);
   if(!handle.equals(client.identity().cardHandle()))throw new IllegalStateException("Thẻ đã thay đổi. Vui lòng thử lại.");
   CardStatus authenticated=client.getStatus();if(required)firstUse.open(handle,input.clone());else customer.open(handle,input.clone());return new CustomerView(handle,authenticated,required);
  }finally{Arrays.fill(input,'\0');try{client.endSession();}catch(CardError ignored){}reportPinStatus(counterDevice==null?null:counterDevice.backend());}
 }
 private void presentCustomer(CustomerView view){
  if(client.state()==ConnectionState.DISCONNECTED){clearCardViews();showMessage("Mất kết nối thẻ. Vui lòng kết nối và nhập lại PIN.",ERROR);return;}
  roles.getSelectionModel().select(counter);firstUseUiOpen=view.pinChangeRequired();customerUiOpen=!firstUseUiOpen;counterServiceSelected=false;observedCardHandle=view.handle();keyboard.clearTarget();
  profile.setText("");message.setText("");keyboardToggle.setSelected(false);readerToggle.setSelected(false);showStatus(view.status());
 }
 private void changeInitialPin(){
  char[] next=firstNewPin.getText().toCharArray(),again=firstRepeatPin.getText().toCharArray();
  try{
   MaintenanceService.pin(next);if(!Arrays.equals(next,again))throw new IllegalArgumentException("Hai PIN mới không khớp.");
   if(InitialPinPolicy.isInitial(next))throw new IllegalArgumentException("PIN mới phải khác PIN mặc định 111111.");
  }catch(IllegalArgumentException error){Arrays.fill(next,'\0');showMessage(error.getMessage(),ERROR);return;}finally{Arrays.fill(again,'\0');}
  var device=counterDevice;if(!firstUse.active()||device==null){Arrays.fill(next,'\0');clearCardViews();showMessage("Phiên đã kết thúc. Nhập lại PIN mặc định để tiếp tục.",INFO);controls();return;}
  char[] previous=firstUse.copyPin();var secrets=firstUse.takeIssued();firstNewPin.clear();firstRepeatPin.clear();
  if(!start(()->{
   try(secrets){firstUse.requireCard(client);var service=new MaintenanceService(client,device.backend(),device.journal());var verified=service.verifyPinForChange(previous.clone());service.changePin(verified,previous.clone(),next.clone());return client.getStatus();}
   finally{Arrays.fill(next,'\0');}
  },current->{clearCardViews();showStatus(current);showMessage("Đã đổi PIN thành công. Nhập PIN mới để sử dụng dịch vụ.",SUCCESS);})){secrets.close();Arrays.fill(next,'\0');}
 }
 private <T>void runCustomer(Callable<T> action,Consumer<T> done){
  var secrets=customer.takeIssued();
  if(!customer.active()){secrets.close();clearCardViews();showMessage("Vui lòng nhập PIN để bắt đầu sử dụng.",INFO);controls();return;}
  if(!start(()->{try(secrets){customer.requireCard(client);return action.call();}},done))secrets.close();
 }
 private void pollStatus(){
  if(closing||busy||polling||cardQueue.isBusy())return;controls();String reader=readers.getValue();if(client.state()==ConnectionState.DISCONNECTED&&reader==null)return;
  var device=counterDevice!=null?counterDevice:busDevice!=null?busDevice:metroDevice;var backend=device==null?null:device.backend();
  polling=true;Task<CardObservation> task=new Task<>(){
   protected CardObservation call()throws Exception{
    if(cardQueue.isBusy())return null;
    CardStatus current;
    if(client.state()==ConnectionState.DISCONNECTED){try{current=client.connect(reader);}catch(CardError error){if(error.kind()==CardError.Kind.NO_CARD)return null;throw error;}}
    else current=client.getStatus();
    String handle=current.lifecycle()!=0?client.identity().cardHandle():null;
    pinStatusReporter.observe(backend,handle,current);
    if(customer.active())customer.requireCard(client);if(firstUse.active())firstUse.requireCard(client);return new CardObservation(current,handle);
   }
  };
  task.setOnSucceeded(e->{polling=false;if(closing||busy||cardQueue.isBusy())return;var observation=task.getValue();if(observation!=null){if(observedCardHandle!=null&&!Objects.equals(observedCardHandle,observation.handle())){clearCardViews();showMessage("Thẻ đã thay đổi. Vui lòng đọc lại thẻ.",INFO);}observedCardHandle=observation.handle();showStatus(observation.status());}controls();});
  task.setOnFailed(e->{polling=false;if(closing||busy||cardQueue.isBusy())return;clearCardViews();observedCardHandle=null;showMessage(task.getException() instanceof CardError?task.getException().getMessage():"Thẻ đã thay đổi hoặc phiên đã kết thúc. Vui lòng đọc lại thẻ.",ERROR);controls();});
  try{worker.execute(task);}catch(RejectedExecutionException error){polling=false;}
 }
 private void reportPinStatus(BackendClient backend){
  if(backend==null||client.state()==ConnectionState.DISCONNECTED)return;
  try{var current=client.getStatus();if(current.lifecycle()!=0)pinStatusReporter.observe(backend,client.identity().cardHandle(),current);}catch(CardError ignored){}
 }
 private Tab tab(String title,javafx.scene.Node content){ScrollPane scroll=new ScrollPane(content);scroll.setFitToWidth(true);Tab result=new Tab(title,scroll);result.setClosable(false);return result;}
 private static void collapseWhenEmpty(Label label){label.visibleProperty().bind(label.textProperty().isNotEmpty());label.managedProperty().bind(label.visibleProperty());}
 private void startBridge(){try{bridgeRuntime.start();bridgeStatus.setText("");bridgeStatus.setTooltip(new Tooltip("Dịch vụ web: http://127.0.0.1:"+bridgeRuntime.port()));ServiceUi.hidden(retryBridge);retryBridge.setDisable(true);}catch(Exception error){bridgeStatus.setText("Chưa kết nối được dịch vụ website.");retryBridge.setVisible(true);retryBridge.setManaged(true);retryBridge.setDisable(false);}}
 private void clearCardViews(){customerUiOpen=false;firstUseUiOpen=false;counterServiceSelected=false;customer.close();firstUse.close();firstNewPin.clear();firstRepeatPin.clear();keyboard.clearTarget();pin.clear();clearProfile();lastStatus=null;if(accountPane!=null)accountPane.clearSecrets();if(maintenancePane!=null)maintenancePane.clearSecrets();if(walletPane!=null)walletPane.clearSecrets();for(TravelPane pane:new TravelPane[]{travelPane,busPane,metroPane})if(pane!=null)pane.clearSecrets();}
 private void refreshReaders(){run(client::readers,names->{readers.getItems().setAll(names);if(!names.isEmpty())readers.getSelectionModel().selectFirst();showMessage(names.isEmpty()?"Không có đầu đọc. Vui lòng kiểm tra kết nối.":"",ERROR);});}
 private void hideMoney(){maintenancePane.hideBalance();walletPane.hideMoney();for(TravelPane pane:new TravelPane[]{travelPane,busPane,metroPane})pane.hideMoney();}
 private void clearProfile(){profile.setText("");}
 private void showStatus(CardStatus current){lastStatus=current;status.setText(roles.getSelectionModel().getSelectedItem()==counter&&customerUiOpen&&customer.active()?"Đã xác thực":current.lifecycle()==0?"Thẻ chưa phát hành":cardStateText());}
 private String cardStateText(){return switch(client.state()){case DISCONNECTED->"Chưa kết nối thẻ";case CONNECTED->"Đã kết nối đầu đọc";case APPLET_SELECTED->"Đã kết nối thẻ mã hóa";case AUTHENTICATED->"Đã xác thực thẻ";case PIN_BLOCKED->"Thẻ đã bị khóa";};}
 private void controls(){
  if(closing)return;
  boolean deviceReady=sessionFor("QUAY_DICH_VU")!=null,atCounter=roles==null||roles.getSelectionModel().getSelectedItem()==counter;
  if((customerUiOpen||firstUseUiOpen)&&(!(firstUseUiOpen?firstUse.active():customer.active())||!deviceReady||client.state()==ConnectionState.DISCONNECTED||client.state()==ConnectionState.PIN_BLOCKED)){clearCardViews();showMessage("Phiên đã kết thúc. Vui lòng nhập lại PIN để sử dụng.",INFO);}
  boolean locked=busy||cardQueue.isBusy(),selected=client.state()!=ConnectionState.DISCONNECTED&&client.state()!=ConnectionState.CONNECTED,active=customerUiOpen&&customer.active()&&deviceReady;
  boolean changing=firstUseUiOpen&&firstUse.active()&&deviceReady,engaged=active||changing;
  refresh.setDisable(locked||engaged);readers.setDisable(locked||engaged);connect.setDisable(locked||engaged||readers.getValue()==null);disconnect.setDisable(locked||!selected);end.setDisable(locked||!engaged);
  firstNewPin.setDisable(locked||!changing);firstRepeatPin.setDisable(locked||!changing);firstChange.setDisable(locked||!changing||firstNewPin.getLength()!=6||firstRepeatPin.getLength()!=6);
  pin.setDisable(locked||engaged||!atCounter||!deviceReady||!selected||client.state()==ConnectionState.PIN_BLOCKED||lastStatus!=null&&lastStatus.lifecycle()==0);
  verify.setDisable(pin.isDisabled()||pin.getLength()!=6);
  if(roles!=null){roles.setDisable(locked);firstUseForm.setVisible(changing);firstUseForm.setManaged(changing);counterTabs.setVisible(active&&counterServiceSelected);counterTabs.setManaged(active&&counterServiceSelected);counterServicePage.setVisible(active&&counterServiceSelected);counterServicePage.setManaged(active&&counterServiceSelected);counterMenu.setVisible(active&&!counterServiceSelected);counterMenu.setManaged(active&&!counterServiceSelected);welcome.setVisible(!engaged);welcome.setManaged(!engaged);counterAccess.setVisible(atCounter&&!engaged);counterAccess.setManaged(atCounter&&!engaged);if(keyboardColumn!=null){keyboardColumn.setVisible(atCounter&&keyboardToggle.isSelected());keyboardColumn.setManaged(keyboardColumn.isVisible());}
   keyboardToggle.setVisible(atCounter);keyboardToggle.setManaged(atCounter);end.setVisible(atCounter&&engaged);end.setManaged(end.isVisible());readerToggle.setDisable(locked);
   welcomeTitle.setText(!deviceReady?"Đang kết nối…":client.state()==ConnectionState.PIN_BLOCKED?"Thẻ bị khóa":lastStatus!=null&&lastStatus.lifecycle()==0?"Thẻ chưa phát hành":!selected?"Đặt thẻ vào đầu đọc":"Nhập PIN");
   welcomeText.setText(!deviceReady?"Kiểm tra thiết bị trong mục Đầu đọc.":client.state()==ConnectionState.PIN_BLOCKED?"Vui lòng liên hệ ADMIN tại quầy để mở khóa thẻ.":lastStatus!=null&&lastStatus.lifecycle()==0?"Phát hành thẻ trên website để tiếp tục.":!selected?"Ứng dụng sẽ tự nhận thẻ.":"Nhập PIN 6 số để tiếp tục.");}
  if(accountPane!=null)accountPane.setBusy(locked||!active);if(maintenancePane!=null)maintenancePane.setBusy(locked||!active);if(walletPane!=null)walletPane.setBusy(locked||!active);if(travelPane!=null)travelPane.setBusy(locked||!active);
  boolean cardReady=selected&&client.state()!=ConnectionState.PIN_BLOCKED&&(lastStatus==null||lastStatus.lifecycle()==1);
  if(busPane!=null)busPane.setBusy(locked||!cardReady);if(metroPane!=null)metroPane.setBusy(locked||!cardReady);
  deviceSessions.forEach(pane->pane.setBusy(locked));retryBridge.setDisable(locked||bridgeRuntime!=null&&bridgeRuntime.port()>0);
  if(client.state()==ConnectionState.DISCONNECTED){if(customerUiOpen)clearCardViews();status.setText("Chưa kết nối thẻ");}else if(lastStatus==null)status.setText(cardStateText());
  status.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("offline"),client.state()==ConnectionState.DISCONNECTED);status.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("blocked"),client.state()==ConnectionState.PIN_BLOCKED);status.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("unissued"),lastStatus!=null&&lastStatus.lifecycle()==0);
 }
 @Override public <T>void run(Callable<T> action,Consumer<T> done){start(action,done);}
 private boolean keepCustomerAfterFailure(Throwable error){
  if(!customerUiOpen||!customer.active()||counterDevice==null||client.state()==ConnectionState.DISCONNECTED||client.state()==ConnectionState.PIN_BLOCKED)return false;
  if(error instanceof BackendClient.Failure failure&&(failure.status()==401||failure.status()==403))return false;
  return !(error instanceof CardError failure)||failure.kind()==CardError.Kind.AUTH_REQUIRED||failure.kind()==CardError.Kind.PROTOCOL;
 }
 private void serviceFailure(Throwable error){
  String text=error instanceof CardError||error instanceof IllegalStateException||error instanceof IllegalArgumentException?error.getMessage():"Thao tác chưa hoàn tất. Kiểm tra kết nối rồi thử lại.";
  if(error instanceof CardError failure&&failure.kind()==CardError.Kind.AUTH_REQUIRED)text="Thẻ chưa chấp nhận xác thực cho thao tác này. Chọn Làm mới để thử lại.";
  message.setText("");
  if(roles.getSelectionModel().getSelectedItem()==bus)busPane.failure(text);
  else if(roles.getSelectionModel().getSelectedItem()==metro)metroPane.failure(text);
  else switch(counterTabs.getSelectionModel().getSelectedIndex()){case 1->walletPane.failure(text);case 2->travelPane.failure(text);case 3->accountPane.failure(text);default->maintenancePane.failure(text);}
 }
 private <T>boolean start(Callable<T> action,Consumer<T> done){
  if(closing||busy)return false;var lease=cardQueue.reserve("DESKTOP");if(lease==null){showMessage("Đầu đọc đang xử lý. Vui lòng chờ.",BUSY);return false;}
  pin.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("input-error"),false);busy=true;controls();showMessage("Đang xử lý…",BUSY);Task<T> task=new Task<>(){protected T call()throws Exception{return action.call();}};
  task.setOnSucceeded(e->{try{busy=false;message.setText("");done.accept(task.getValue());}finally{lease.close();controls();}});
  task.setOnFailed(e->{try{busy=false;Throwable error=task.getException();if(keepCustomerAfterFailure(error))serviceFailure(error);else{clearCardViews();pin.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("input-error"),error instanceof CardError cardError&&(cardError.kind()==CardError.Kind.WRONG_PIN||cardError.kind()==CardError.Kind.BLOCKED));showMessage(error instanceof CardError||error instanceof IllegalStateException||error instanceof IllegalArgumentException?error.getMessage():"Thao tác chưa hoàn tất. Kiểm tra kết nối hoặc liên hệ người quản trị.",ERROR);}}finally{lease.close();controls();}});
  try{worker.execute(task);return true;}catch(RejectedExecutionException error){lease.close();busy=false;controls();return false;}
 }
 @Override public void stop(){closing=true;clearCardViews();if(bridgeRuntime!=null)bridgeRuntime.close();worker.execute(()->{try{client.disconnect();}catch(CardError ignored){}deviceSessions.forEach(DeviceSessionPane::close);synchronized(this){if(sharedJournal!=null)try{sharedJournal.close();}catch(Exception ignored){}}});worker.shutdown();}
 public static void main(String[] args){launch(args);}
}
