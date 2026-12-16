package org.apache.olingo.jpa.processor.core.exception;

import java.util.Locale;

import org.apache.olingo.server.api.ODataApplicationException;

public class ODataSecurityException extends ODataApplicationException {

  private static final long serialVersionUID = -7281453773718997948L;

  public ODataSecurityException(String msg, int statusCode, Locale locale) {
    super(msg, statusCode, locale);
  }

  public ODataSecurityException(String msg, int statusCode, Locale locale, String oDataErrorCode) {
    super(msg, statusCode, locale, oDataErrorCode);
  }

  public ODataSecurityException(String msg, int statusCode, Locale locale, Throwable cause, String oDataErrorCode) {
    super(msg, statusCode, locale, cause, oDataErrorCode);
  }

  public ODataSecurityException(String msg, int statusCode, Locale locale, Throwable cause) {
    super(msg, statusCode, locale, cause);
  }

  
}
