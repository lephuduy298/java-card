package vn.transport.backend.security.storage;

import java.nio.file.Path;
import java.sql.*;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StorageConfigurationTest {
    @TempDir Path directory;
    final StorageConfiguration configuration=new StorageConfiguration();

    @Test void explicitEncryptedModeRequiresAnExistingValidKeyFile()throws Exception{
        assertFalse(configuration.storedFields(false,"").enabled());
        assertThrows(IllegalStateException.class,()->configuration.storedFields(true,""));
        Path missing=directory.resolve("missing.keys");
        assertThrows(java.io.IOException.class,()->configuration.storedFields(true,missing.toString()));
        assertFalse(java.nio.file.Files.exists(missing));
        DatabaseKeyRing.createNew(missing);
        assertTrue(configuration.storedFields(true,missing.toString()).enabled());
    }

    private void guard(String schema,boolean marker,long tables,int version,boolean allowed)throws Exception{
        var source=mock(DataSource.class);var connection=mock(Connection.class);
        var statement=mock(Statement.class);var metadata=mock(DatabaseMetaData.class);
        var database=mock(ResultSet.class);var markerRows=mock(ResultSet.class);
        var tableCount=mock(ResultSet.class);var versionRows=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT DATABASE()")).thenReturn(database);when(database.getString(1)).thenReturn(schema);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getTables(schema,null,"encrypted_storage_version",new String[]{"TABLE"})).thenReturn(markerRows);
        when(markerRows.next()).thenReturn(marker);
        when(statement.executeQuery("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()")).thenReturn(tableCount);
        when(tableCount.getLong(1)).thenReturn(tables);
        when(statement.executeQuery("SELECT version FROM encrypted_storage_version")).thenReturn(versionRows);
        when(versionRows.next()).thenReturn(true);when(versionRows.getInt(1)).thenReturn(version);
        var flyway=mock(Flyway.class);var strategy=configuration.encryptedSchemaGuard(new StoredFields(),source);
        if(allowed){strategy.migrate(flyway);verify(flyway).migrate();}
        else{assertThrows(IllegalStateException.class,()->strategy.migrate(flyway));verify(flyway,never()).migrate();}
        verify(connection).close();
    }
    @Test void existingLegacySchemaIsRejectedBeforeFlyway()throws Exception{guard("transport_admin_test",false,20,0,false);}
    @Test void nonemptyUnmarkedSchemaIsRejectedBeforeFlyway()throws Exception{guard("transport_crypto_test",false,1,0,false);}
    @Test void emptyAllowlistedSchemaMayInitialize()throws Exception{guard("transport_crypto_test",false,0,0,true);}
    @Test void explicitlyResetAdminSchemaMayInitializeAndRestart()throws Exception{
        guard("transport_admin",false,0,0,true);guard("transport_admin",true,29,1,true);
    }
    @Test void adminSchemaStillRejectsLegacyDataAndUnknownEncryptionVersion()throws Exception{
        guard("transport_admin",false,28,0,false);guard("transport_admin",true,29,99,false);
    }
    @Test void plaintextStartupCannotOpenAnEncryptedSchema()throws Exception{
        var source=mock(DataSource.class);var connection=mock(Connection.class);var metadata=mock(DatabaseMetaData.class);var marker=mock(ResultSet.class);
        when(source.getConnection()).thenReturn(connection);when(connection.getCatalog()).thenReturn("transport_admin");when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getTables("transport_admin",null,"encrypted_storage_version",new String[]{"TABLE"})).thenReturn(marker);
        var strategy=configuration.plaintextSchemaGuard(source);var flyway=mock(Flyway.class);
        when(marker.next()).thenReturn(true);assertThrows(IllegalStateException.class,()->strategy.migrate(flyway));verify(flyway,never()).migrate();
        when(marker.next()).thenReturn(false);strategy.migrate(flyway);verify(flyway).migrate();
    }
    @Test void encryptedSchemaMayRestartButUnknownVersionIsRejected()throws Exception{
        guard("transport_crypto_demo",true,30,1,true);guard("transport_crypto_test",true,30,99,false);
    }
}
