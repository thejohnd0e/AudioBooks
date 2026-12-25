package link.intertop.audiobooks.smb;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSourceException;
import com.hierynomus.mssmb2.SMBApiException;
import java.net.UnknownHostException;

/** Why a network folder did not answer as asked; to Media3 a data source error with the code of its kind. */
@OptIn(markerClass = UnstableApi.class)
public final class SmbFailure extends DataSourceException {

    public enum Kind {
        /** No server of that name. */
        HOST(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
        /** The server is off, unreachable or stopped answering. */
        UNREACHABLE(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
        /** The login or the password is refused. */
        LOGIN(PlaybackException.ERROR_CODE_IO_NO_PERMISSION),
        /** This login may not read or delete it, or it is in use. */
        DENIED(PlaybackException.ERROR_CODE_IO_NO_PERMISSION),
        /** No such shared folder, folder or file. */
        MISSING(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND),
        /** This device has no such network folder set up, or no longer knows its password. */
        NOT_SET_UP(PlaybackException.ERROR_CODE_IO_NO_PERMISSION),
        /** More files than one book can have. */
        TOO_LARGE(PlaybackException.ERROR_CODE_IO_UNSPECIFIED),
        /** The file is another one than when the chapter was opened. */
        CHANGED(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE);

        final int code;

        Kind(int code) {
            this.code = code;
        }
    }

    @NonNull
    public final Kind kind;

    public SmbFailure(@NonNull Kind kind, @Nullable Throwable cause) {
        super(kind.name(), cause, kind.code);
        this.kind = kind;
    }

    /** Network trouble that may pass by itself; anything else answers the same next time. */
    public boolean mayPass() {
        return kind == Kind.HOST || kind == Kind.UNREACHABLE;
    }

    @NonNull
    static SmbFailure of(@NonNull Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SmbFailure) {
                return (SmbFailure) t;
            }
            if (t instanceof UnknownHostException) {
                return new SmbFailure(Kind.HOST, e);
            }
            if (t instanceof SMBApiException) {
                return new SmbFailure(kindOf(((SMBApiException) t).getStatus().name()), e);
            }
        }
        return new SmbFailure(Kind.UNREACHABLE, e);
    }

    /** The kind of an NT status, by its name. */
    @NonNull
    static Kind kindOf(@NonNull String status) {
        switch (status) {
            case "STATUS_LOGON_FAILURE":
            case "STATUS_PASSWORD_EXPIRED":
            case "STATUS_PASSWORD_MUST_CHANGE":
            case "STATUS_ACCOUNT_DISABLED":
            case "STATUS_ACCOUNT_LOCKED_OUT":
            case "STATUS_ACCOUNT_RESTRICTION":
            case "STATUS_LOGON_TYPE_NOT_GRANTED":
            case "STATUS_NO_SUCH_USER":
            case "STATUS_WRONG_PASSWORD":
                return Kind.LOGIN;
            case "STATUS_ACCESS_DENIED":
            case "STATUS_SHARING_VIOLATION":
            case "STATUS_CANNOT_DELETE":
            case "STATUS_DIRECTORY_NOT_EMPTY":
                return Kind.DENIED;
            case "STATUS_BAD_NETWORK_NAME":
            case "STATUS_BAD_NETWORK_PATH":
            case "STATUS_OBJECT_NAME_NOT_FOUND":
            case "STATUS_OBJECT_NAME_INVALID":
            case "STATUS_OBJECT_PATH_NOT_FOUND":
            case "STATUS_NO_SUCH_FILE":
            case "STATUS_DELETE_PENDING":
            case "STATUS_NOT_A_DIRECTORY":
            case "STATUS_FILE_IS_A_DIRECTORY":
                return Kind.MISSING;
            default:
                return Kind.UNREACHABLE;
        }
    }
}
