package su.nnedition.kord.dao;

import su.nnedition.kord.domain.user.User;
import su.nnedition.kord.domain.user.User.Role;
import su.nnedition.kord.domain.user.UserCredential;
import su.nnedition.kord.domain.user.UserCredential.App;
import org.junit.Before;
import org.junit.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;


/**
 * Unit test of {@link UserDao}.
 *
 * @author Sindre Mehus
 */
public class UserDaoTestCase extends DaoTestCase {

    @Before
    public void setUp() {
        getJdbcHelper().update("delete from user_credentials");
        getJdbcHelper().update("delete from users");
    }

    @Test
    public void testCreateUser() {
        User user = new User("sindre", "sindre@activeobjects.no", 1000L, 2000L, 3000L, Set.of(Role.ADMIN, Role.COMMENT, Role.COVERART, Role.PLAYLIST, Role.STREAM, Role.SETTINGS));
        UserCredential uc = new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR);
        daos().getUserDao().createUser(user, uc);

        User newUser = daos().getUserDao().getAllUsers().get(0);
        assertThat(newUser).isEqualToComparingFieldByField(user);
        assertThat(daos().getUserDao().getCredentials("sindre", App.KORDINATOR).get(0)).isEqualToComparingFieldByField(uc);
    }

    @Test
    public void testCreateUserTransactionalError() {
        User user = new User("muff1nman5", "noemail") {
            @Override
            public Set<Role> getRoles() {
                throw new RuntimeException();
            }
        };

        user.setRoles(Set.of(Role.ADMIN));
        UserCredential uc = new UserCredential("muff1nman5", "muff1nman5", "secret", "noop", App.KORDINATOR);

        assertThatExceptionOfType(RuntimeException.class).isThrownBy(() -> createTestUser(user, uc));
        assertThat(daos().getUserDao().getUserByName("muff1nman5", true)).isNull();

        User user2 = new User("muff1nman6", "noemail");
        UserCredential uc2 = new UserCredential("muff1nman6", "muff1nman6", "secret", "noop", App.KORDINATOR) {
            @Override
            public String getCredential() {
                throw new RuntimeException();
            }
        };

        assertThatExceptionOfType(RuntimeException.class).isThrownBy(() -> createTestUser(user2, uc2));
        assertThat(daos().getUserDao().getUserByName("muff1nman6", true)).isNull();
    }

    private void createTestUser(User user, UserCredential uc) {
        inNewTransaction(() -> daos().getUserDao().createUser(user, uc));
    }

    @Test
    public void testUpdateUser() {
        User user = new User("sindre", null);
        user.setRoles(Set.of(Role.ADMIN, Role.COMMENT, Role.COVERART, Role.PLAYLIST, Role.STREAM, Role.SETTINGS));
        UserCredential uc = new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR);
        daos().getUserDao().createUser(user, uc);

        user.setEmail("sindre@foo.bar");
        user.setBytesStreamed(1);
        user.setBytesDownloaded(2);
        user.setBytesUploaded(3);
        user.setRoles(Set.of(Role.DOWNLOAD, Role.UPLOAD));

        daos().getUserDao().updateUser(user);

        assertThat(daos().getUserDao().getAllUsers().get(0)).isEqualToComparingFieldByField(user);
        assertThat(daos().getUserDao().getCredentials("sindre", App.KORDINATOR).get(0)).isEqualToComparingFieldByField(uc);
    }

    @Test
    public void testUpdateCredential() {
        User user = new User("sindre", null);
        user.setRoles(Set.of(Role.ADMIN, Role.COMMENT, Role.COVERART));
        UserCredential uc = new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR);
        daos().getUserDao().createUser(user, uc);

        UserCredential newCreds = new UserCredential(uc);
        newCreds.setCredential("foo");

        daos().getUserDao().updateCredential(uc, newCreds);

        assertThat(daos().getUserDao().getAllUsers().get(0)).isEqualToComparingFieldByField(user);
        assertThat(daos().getUserDao().getCredentials("sindre", App.KORDINATOR).get(0)).isEqualToComparingFieldByField(newCreds);
    }

    @Test
    public void testGetUserByName() {
        User user = new User("sindre", null);
        daos().getUserDao().createUser(user, new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR));

        assertThat(daos().getUserDao().getUserByName("sindre", true)).isEqualToComparingFieldByField(user);

        assertNull("Error in getUserByName().", daos().getUserDao().getUserByName("sindre2", true));
        // assertNull("Error in getUserByName().", daos().getUserDao().getUserByName("Sindre ", true)); // depends on the collation of the DB
        assertNull("Error in getUserByName().", daos().getUserDao().getUserByName("bente", true));
        assertNull("Error in getUserByName().", daos().getUserDao().getUserByName("", true));
        assertNull("Error in getUserByName().", daos().getUserDao().getUserByName(null, true));
    }

    @Test
    public void testDeleteUser() {
        assertEquals("Wrong number of users.", 0, daos().getUserDao().getAllUsers().size());

        daos().getUserDao().createUser(new User("sindre", null), new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR));
        assertEquals("Wrong number of users.", 1, daos().getUserDao().getAllUsers().size());

        daos().getUserDao().createUser(new User("bente", null), new UserCredential("bente", "bente", "secret", "noop", App.KORDINATOR));
        assertEquals("Wrong number of users.", 2, daos().getUserDao().getAllUsers().size());

        daos().getUserDao().deleteUser("sindre");
        assertEquals("Wrong number of users.", 1, daos().getUserDao().getAllUsers().size());

        daos().getUserDao().deleteUser("bente");
        assertEquals("Wrong number of users.", 0, daos().getUserDao().getAllUsers().size());
    }

    @Test
    public void testGetRolesForUser() {
        User user = new User("sindre", null);
        user.setRoles(Set.of(Role.ADMIN, Role.COMMENT, Role.STREAM, Role.SETTINGS));
        daos().getUserDao().createUser(user, new UserCredential("sindre", "sindre", "secret", "noop", App.KORDINATOR));

        Set<Role> roles = daos().getUserDao().getUserByName("sindre", true).getRoles();
        assertThat(roles).containsOnly(Role.ADMIN, Role.COMMENT, Role.STREAM, Role.SETTINGS);
    }

    private void inNewTransaction(Runnable action) {
        database.getPersistence().getTransactionManager().executeWithoutResult(
                new TransactionManager.TransactionDefinition(
                        TransactionManager.PROPAGATION_REQUIRES_NEW,
                        TransactionManager.ISOLATION_DEFAULT),
                status -> action.run());
    }
}
