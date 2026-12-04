package vn.transport.desktop.ui;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;
import java.util.Arrays;
import java.util.concurrent.*;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.PcscTransport;
import vn.transport.desktop.model.*;

public final class TransportApp extends Application implements BackgroundRunner {
    private final CardClient client;
    private final int bridgePort;
    private final String bridgeBackend;
    private final java.nio.file.Path bridgeCredential,bridgeJournal;
    public TransportApp(){this(new CardClient(new PcscTransport()),8765,System.getProperty("transport.backend","http://127.0.0.1:8080"),null,null);}
    public TransportApp(CardClient client,int port,String backend,java.nio.file.Path credential,java.nio.file.Path journal){this.client=client;bridgePort=port;bridgeBackend=backend;bridgeCredential=credential;bridgeJournal=journal;}
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "card-queue"); t.setDaemon(true); return t;
    });
    private final vn.transport.desktop.application.CardTaskQueue cardQueue=new vn.transport.desktop.application.CardTaskQueue(worker);
    private vn.transport.desktop.bridge.LocalBridgeRuntime bridgeRuntime;
    private DeviceSessionPane deviceSession;
    private final Label bridgeStatus=new Label(),activity=new Label("Sẵn sàng.");
    private final Button retryBridge=new Button("Thử lại dịch vụ web");
    private TravelPane busPane,metroPane;
    private String deviceRole="";
    private final ComboBox<String> readers = new ComboBox<>();
    private final PasswordField pin = new PasswordField();
    private final Label status = new Label("DISCONNECTED"), message = new Label(""), profile = new Label("");
    private final Button refresh = new Button("Tìm đầu đọc"), connect = new Button("Kết nối"),
        verify = new Button("Xác thực và đọc hồ sơ"), end = new Button("Kết thúc phiên"), disconnect = new Button("Ngắt kết nối");
    private boolean busy;
    private volatile boolean closing;
    private IssuancePane issuancePane;
    private MaintenancePane maintenancePane;
    private WalletPane walletPane;
    private TravelPane travelPane;
    private CardStatus lastStatus;

    @Override public void start(Stage stage) {
        pin.setPromptText("PIN thẻ, 6 chữ số");pin.setId("card-pin");readers.setId("card-reader");connect.setId("connect-card");status.setId("card-status");
        cardQueue.onChange(owner->Platform.runLater(()->{
            if(closing)return;
            if("WEB".equals(owner)){pin.clear();clearProfile();if(maintenancePane!=null)maintenancePane.clearSecrets();if(walletPane!=null)walletPane.clearSecrets();if(travelPane!=null)travelPane.clearSecrets();if(issuancePane!=null)issuancePane.clearSecrets();lastStatus=null;}
            if("WEB".equals(owner)){if(busPane!=null)busPane.clearSecrets();if(metroPane!=null)metroPane.clearSecrets();}
            activity.setText(owner==null?"Sẵn sàng.":owner.startsWith("WEB")?"Website đang sử dụng đầu đọc.":"JavaFX đang xử lý.");controls();
        }));
        message.setWrapText(true); profile.setWrapText(true);
        VBox root = new VBox(12, new Label("Thẻ giao thông — Kết nối và đọc hồ sơ"),
            new Label("Dữ liệu giả. Hồ sơ chưa mã hóa AES. PC/SC cục bộ được tin cậy."),
            new HBox(8, readers, refresh, connect, disconnect), status, pin,
            new HBox(8, verify, end), profile, message);
        root.setPadding(new Insets(20));
        refresh.setOnAction(e -> refreshReaders());
        connect.setOnAction(e -> {
            String reader = readers.getValue(); clearCardViews();
            run(() -> client.connect(reader), this::showStatus);
        });
        verify.setOnAction(e -> {
            char[] input = pin.getText().toCharArray(); pin.clear(); clearProfile();
            run(() -> {
                try { client.verifyPin(input); return client.readProfile(); }
                finally { Arrays.fill(input, '\0');try{client.endSession();}catch(CardError ignored){} }
            }, p -> { profile.setText("Mã thẻ: " + p.cardId() + "\nHọ tên: " + p.name()); message.setText("Xác thực thành công."); });
        });
        end.setOnAction(e -> { pin.clear(); clearProfile(); run(() -> { client.endSession(); return client.getStatus(); }, this::showStatus); });
        disconnect.setOnAction(e -> { clearCardViews(); run(() -> { client.disconnect(); return "Đã ngắt kết nối."; }, message::setText); });
        readers.setOnAction(e -> controls());
        issuancePane=new IssuancePane(client,this);maintenancePane=new MaintenancePane(client,this);walletPane=new WalletPane(client,this);
        travelPane=new TravelPane(client,this,"QUAY_DICH_VU");busPane=new TravelPane(client,this,"TRAM_XE_BUYT");metroPane=new TravelPane(client,this,"TRAM_TAU_DIEN");
        TabPane counterTabs=new TabPane(tab("Phát hành thẻ",issuancePane),tab("Hồ sơ, ảnh và PIN",maintenancePane),tab("Ví và nạp tiền",walletPane),tab("Vé tháng",travelPane));
        Tab counter=new Tab("Quầy dịch vụ",counterTabs),bus=tab("Trạm xe buýt",busPane),metro=tab("Trạm tàu điện",metroPane);
        counter.setClosable(false);TabPane roles=new TabPane(counter,bus,metro);roles.setId("role-tabs");for(Tab t:roles.getTabs())t.setDisable(true);
        var rootPath=vn.transport.desktop.application.DesktopPaths.root();var credential=bridgeCredential==null?rootPath.resolve(".local/terminal-credentials.properties"):bridgeCredential;var journal=bridgeJournal==null?rootPath.resolve(".local/issuance-journal.sqlite"):bridgeJournal;
        deviceSession=new DeviceSessionPane(this,bridgeBackend,credential,journal);
        deviceSession.beforeLogin(()->{if(client.state()!=ConnectionState.DISCONNECTED&&client.state()!=ConnectionState.CONNECTED)client.endSession();return null;});
        deviceSession.onSession(s->{deviceRole=s==null?"":s.role();clearCardViews();boolean quay=deviceRole.equals("QUAY_DICH_VU"),isBus=deviceRole.equals("TRAM_XE_BUYT"),isMetro=deviceRole.equals("TRAM_TAU_DIEN");
          var b=s==null?null:s.backend();var j=s==null?null:s.journal();issuancePane.session(quay?b:null,j);maintenancePane.session(quay?b:null,j);walletPane.session(quay?b:null,j);travelPane.session(quay?b:null,j,deviceRole);busPane.session(isBus?b:null,j,deviceRole);metroPane.session(isMetro?b:null,j,deviceRole);
          counter.setDisable(!quay);bus.setDisable(!isBus);metro.setDisable(!isMetro);if(s!=null)roles.getSelectionModel().select(quay?counter:isBus?bus:metro);controls();
        });
        bridgeRuntime=new vn.transport.desktop.bridge.LocalBridgeRuntime(bridgePort,bridgeBackend,credential,journal,client,cardQueue);
        bridgeStatus.setId("web-connection-status");activity.setId("card-task-status");retryBridge.setId("retry-web-connection");retryBridge.setOnAction(e->startBridge());
        VBox common=new VBox(deviceSession,root);root.setSpacing(5);root.setPadding(new Insets(10));
        BorderPane layout=new BorderPane(roles);layout.setTop(common);layout.setBottom(new VBox(4,new HBox(8,bridgeStatus,retryBridge),activity));
        stage.setTitle("Transport Card — Quầy/trạm");stage.setScene(new Scene(layout,1050,900));
        stage.setOnCloseRequest(e->{if(busy||cardQueue.isBusy()){e.consume();message.setText("Đang xử lý thẻ. Chờ hoàn tất trước khi đóng ứng dụng.");new Alert(Alert.AlertType.INFORMATION,"Đang xử lý thẻ. Chờ hoàn tất trước khi đóng ứng dụng.",ButtonType.OK).show();}});
        stage.show();startBridge();
        refreshReaders();
        // Poll through the same queue. Also detects simulator removal while the UI is idle.
        worker.scheduleWithFixedDelay(() -> Platform.runLater(() -> {
            if (!closing && !busy && !cardQueue.isBusy() && client.state() != ConnectionState.DISCONNECTED)
                run(client::getStatus, this::showStatus, false);
        }), 2, 2, TimeUnit.SECONDS);
    }
    private Tab tab(String title,javafx.scene.Node content){ScrollPane scroll=new ScrollPane(content);scroll.setFitToWidth(true);Tab tab=new Tab(title,scroll);tab.setClosable(false);return tab;}
    private void startBridge(){try{bridgeRuntime.start();bridgeStatus.setText("Dịch vụ web: http://127.0.0.1:"+bridgeRuntime.port());retryBridge.setDisable(true);}catch(Exception e){bridgeStatus.setText("Dịch vụ web chưa chạy. Kiểm tra credential quầy và cổng "+bridgePort+".");retryBridge.setDisable(false);}}
    private void clearCardViews(){pin.clear();clearProfile();lastStatus=null;if(issuancePane!=null)issuancePane.clearSecrets();if(maintenancePane!=null)maintenancePane.clearSecrets();if(walletPane!=null)walletPane.clearSecrets();if(travelPane!=null)travelPane.clearSecrets();if(busPane!=null)busPane.clearSecrets();if(metroPane!=null)metroPane.clearSecrets();}
    private void refreshReaders() {
        run(client::readers, names -> {
            readers.getItems().setAll(names);
            if (!names.isEmpty()) readers.getSelectionModel().selectFirst();
            message.setText(names.isEmpty() ? "Không có đầu đọc PC/SC. Hãy bật đầu đọc ảo JCIDE." : "Đã tìm thấy " + names.size() + " đầu đọc.");
        });
    }
    private void clearProfile() { profile.setText(""); }
    private void showStatus(CardStatus s) {
        lastStatus=s;
        status.setText(client.state() + " | Giao thức " + s.version() + (s.lifecycle()==0?" | Chưa phát hành":" | Còn "+s.tries()+" lần thử PIN"));
        if (client.state() == ConnectionState.PIN_BLOCKED || client.state() == ConnectionState.DISCONNECTED) clearProfile();
    }
    private void controls() {
        boolean locked=busy||cardQueue.isBusy();
        boolean selected = client.state() != ConnectionState.DISCONNECTED && client.state() != ConnectionState.CONNECTED;
        refresh.setDisable(locked); readers.setDisable(locked); connect.setDisable(locked || readers.getValue() == null);
        disconnect.setDisable(locked || !selected); end.setDisable(locked || !selected);
        verify.setDisable(locked || !deviceRole.equals("QUAY_DICH_VU") || !selected || client.state() == ConnectionState.PIN_BLOCKED || (lastStatus!=null&&lastStatus.lifecycle()==0));
        pin.setDisable(verify.isDisabled());
        if(issuancePane!=null) issuancePane.setBusy(locked);
        if(maintenancePane!=null) maintenancePane.setBusy(locked);
        if(walletPane!=null) walletPane.setBusy(locked);
        if(travelPane!=null) travelPane.setBusy(locked);
        if(busPane!=null)busPane.setBusy(locked);if(metroPane!=null)metroPane.setBusy(locked);if(deviceSession!=null)deviceSession.setBusy(locked);
        retryBridge.setDisable(locked||bridgeRuntime!=null&&bridgeRuntime.port()>0);
        if(client.state()==ConnectionState.DISCONNECTED) { clearCardViews();status.setText("DISCONNECTED"); }
    }
    @Override public <T> void run(Callable<T> action, java.util.function.Consumer<T> done) { run(action, done, true); }
    private <T> void run(Callable<T> action, java.util.function.Consumer<T> done, boolean foreground) {
        if (closing || busy) return;
        var lease=cardQueue.reserve("DESKTOP");if(lease==null){message.setText("Đầu đọc đang xử lý thao tác khác. Vui lòng chờ.");return;}
        busy = true; controls();
        if (foreground) message.setText("Đang xử lý…");
        Task<T> task = new Task<>() { @Override protected T call() throws Exception { return action.call(); } };
        task.setOnSucceeded(e -> {try{busy=false;if(foreground)message.setText("Đã xử lý.");done.accept(task.getValue());}finally{lease.close();controls();}});
        task.setOnFailed(e -> {try{
            busy = false; pin.clear(); clearProfile();
            Throwable error = task.getException();
            String sw = error instanceof CardError ce && ce.sw() >= 0 ? String.format(" (SW=%04X)", ce.sw()) : "";
            message.setText((error instanceof CardError || error instanceof IllegalStateException || error instanceof IllegalArgumentException ? error.getMessage() : "Không xử lý được. Kiểm tra backend, file credential và kết nối thẻ.") + sw);
            status.setText(client.state().name()); controls();
            if(issuancePane!=null) {
                issuancePane.failure(message.getText());
                if(maintenancePane!=null)maintenancePane.failure(message.getText());
                if(walletPane!=null)walletPane.failure(message.getText());
                if(travelPane!=null)travelPane.failure(message.getText());
                if(busPane!=null)busPane.failure(message.getText());if(metroPane!=null)metroPane.failure(message.getText());
                Alert alert=new Alert(Alert.AlertType.ERROR,message.getText(),ButtonType.OK); alert.setHeaderText("Thao tác chưa hoàn tất"); alert.show();
            }
        }finally{lease.close();controls();}});
        try{worker.execute(task);}catch(RejectedExecutionException ex){lease.close();busy=false;controls();}
    }
    @Override public void stop() {
        closing = true; clearCardViews();if(bridgeRuntime!=null)bridgeRuntime.close();
        worker.execute(() -> { try { client.disconnect(); } catch (CardError ignored) { } if(deviceSession!=null)deviceSession.close(); });
        worker.shutdown();
    }
    public static void main(String[] args) { launch(args); }
}
