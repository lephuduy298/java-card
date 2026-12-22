package vn.transport.backend;

import java.time.LocalDate;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import vn.transport.backend.issuance.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest @ActiveProfiles("test")
class IssuanceConcurrencyIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired IssuanceService issuance;

    @BeforeEach void testDatabaseOnly() {
        assertEquals("transport_admin_test",jdbc.queryForObject("SELECT DATABASE()",String.class));
    }

    @Test void concurrentNewRequestsReceiveDistinctCardCodes() throws Exception { reserveConcurrently(false,false); }
    @Test void concurrentRetriesKeepOneIssuanceAndOneCardCode() throws Exception { reserveConcurrently(true,false); }
    @Test void concurrentWebRequestsReceiveDistinctCardCodes() throws Exception { reserveConcurrently(false,true); }
    @Test void concurrentWebRetriesKeepOneIssuanceAndOneCardCode() throws Exception { reserveConcurrently(true,true); }

    @Test void concurrentWebRequestsCannotReplaceThePhotoOfTheWinningRequest() throws Exception {
        String actor="code_photo_"+UUID.randomUUID();UUID request=UUID.randomUUID();
        var image=new BufferedImage(16,16,BufferedImage.TYPE_INT_RGB);
        var bytes=new ByteArrayOutputStream();ImageIO.write(image,"png",bytes);
        String photo=Base64.getEncoder().encodeToString(bytes.toByteArray());
        try(var pool=Executors.newFixedThreadPool(2)) {
            var start=new CountDownLatch(1);var futures=new ArrayList<Future<IssuanceService.Card>>();
            for(String input:new String[]{null,photo})futures.add(pool.submit(()->{
                assertTrue(start.await(5,TimeUnit.SECONDS));
                try{return issuance.prepareWeb(request,"Nguyễn Văn An",LocalDate.of(2000,1,1),0,input,actor);}
                catch(IssuanceFailure error){assertEquals(409,error.status);assertEquals("REQUEST_CONFLICT",error.code);return null;}
            }));
            start.countDown();var winners=new ArrayList<IssuanceService.Card>();
            for(var future:futures){var winner=future.get(15,TimeUnit.SECONDS);if(winner!=null)winners.add(winner);}
            assertEquals(1,winners.size());var winner=winners.getFirst();
            assertEquals(winner.id(),issuance.prepareWeb(request,"Nguyễn Văn An",LocalDate.of(2000,1,1),0,winner.photoDigest()==null?null:photo,actor).id());
            assertEquals(winner.photoDigest(),jdbc.queryForObject("SELECT photo_digest FROM card_issuances WHERE id=?",String.class,winner.id()));
            assertEquals(winner.photoDigest()==null?0:1,jdbc.queryForObject("SELECT COUNT(*) FROM issuance_request_photos WHERE issuance_id=?",Integer.class,winner.id()));
        } finally {
            jdbc.update("DELETE p FROM issuance_request_photos p JOIN card_issuances c ON c.id=p.issuance_id WHERE c.created_by=?",actor);
            jdbc.update("DELETE FROM card_issuances WHERE created_by=?",actor);
            jdbc.update("DELETE FROM audit_logs WHERE actor=?",actor);
        }
    }

    private void reserveConcurrently(boolean sameRequest,boolean web) throws Exception {
        String terminal="CODE-"+UUID.randomUUID(),actor="code_test_"+UUID.randomUUID();
        jdbc.update("INSERT INTO terminals(terminal_id,name,role,key_hash) VALUES(?,'Code sequence','QUAY_DICH_VU',?)",terminal,TerminalBootstrap.hash("c".repeat(64)));
        try(var pool=Executors.newFixedThreadPool(4)) {
            var start=new CountDownLatch(1);UUID shared=UUID.randomUUID();
            var futures=new ArrayList<Future<IssuanceService.Card>>();
            for(int i=0;i<12;i++)futures.add(pool.submit(()->{
                assertTrue(start.await(5,TimeUnit.SECONDS));
                UUID request=sameRequest?shared:UUID.randomUUID();
                return web?issuance.prepareWeb(request,"Nguyễn Văn An",LocalDate.of(2000,1,1),0,null,actor)
                    :issuance.reserve(request,"Nguyễn Văn An",LocalDate.of(2000,1,1),0,actor,terminal);
            }));
            start.countDown();var codes=new HashSet<String>();var ids=new HashSet<String>();
            for(var future:futures){var card=future.get(15,TimeUnit.SECONDS);assertTrue(card.cardCode().matches("TC[0-9]{10,22}"));codes.add(card.cardCode());ids.add(card.id());}
            assertEquals(sameRequest?1:12,codes.size());assertEquals(codes.size(),ids.size());
            assertEquals(codes.size(),jdbc.queryForObject("SELECT COUNT(*) FROM card_issuances WHERE created_by=?",Integer.class,actor));
        } finally {
            jdbc.update("DELETE FROM card_issuances WHERE created_by=?",actor);
            jdbc.update("DELETE FROM terminals WHERE terminal_id=?",terminal);
            jdbc.update("DELETE FROM audit_logs WHERE actor=?",actor);
        }
    }
}
