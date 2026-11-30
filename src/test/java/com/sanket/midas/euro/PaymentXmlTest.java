package com.sanket.midas.euro;

import com.sanket.midas.exception.InvalidMoneyAmountException;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class PaymentXmlTest {
    private static final String XML = """
            <CreditTransfer xmlns="urn:midas:lab:credit-transfer:1">
              <EndToEndId>00000000-0000-4000-8000-000000000001</EndToEndId>
              <DebtorIBAN>DE89370400440532013000</DebtorIBAN>
              <CreditorIBAN>IT60X0542811101000000123456</CreditorIBAN>
              <CreditorName>Demo Payee</CreditorName>
              <InstdAmt Ccy="EUR">12.50</InstdAmt>
              <AcknowledgeDiscrepancy>false</AcknowledgeDiscrepancy>
            </CreditTransfer>
            """;

    @Test void validatesIbanChecksumAndSupportedStructure() {
        assertEquals("DE89370400440532013000",Iban.normalize("de89 3704 0044 0532 0130 00"));
        assertEquals("IT60X0542811101000000123456",Iban.normalize("IT60X0542811101000000123456"));
        assertThrows(InvalidMoneyAmountException.class,()->Iban.normalize("DE00370400440532013000"));
        assertThrows(InvalidMoneyAmountException.class,()->Iban.normalize("FR1420041010050500013M02606"));
    }
    @Test void acceptsLocalXmlInstruction() {
        var parsed=PaymentXml.parse(XML);
        assertEquals(new BigDecimal("12.50"),parsed.amount());
        assertEquals("Demo Payee",parsed.creditorName());
        assertFalse(parsed.acknowledgeDiscrepancy());
    }
    @Test void schemaRejectsMissingFieldsUnknownAttributesAndMalformedIdentifiers() {
        assertThrows(InvalidMoneyAmountException.class, () -> PaymentXml.parse(XML.replace(
                "<CreditorName>Demo Payee</CreditorName>", "")));
        assertThrows(InvalidMoneyAmountException.class, () -> PaymentXml.parse(XML.replace(
                "<CreditorName>", "<CreditorName extra=\"unexpected\">")));
        assertThrows(InvalidMoneyAmountException.class, () -> PaymentXml.parse(XML.replace(
                "00000000-0000-4000-8000-000000000001", "0-0-4-8-1")));
        assertThrows(InvalidMoneyAmountException.class, () -> PaymentXml.parse(XML.replace("12.50", "0.00")));
        assertThrows(InvalidMoneyAmountException.class, () -> PaymentXml.parse(XML.replace(
                "urn:midas:lab:credit-transfer:1", "urn:unknown")));
    }

    @Test void rejectsExternalEntitiesAndInvalidFields() {
        assertThrows(InvalidMoneyAmountException.class,()->PaymentXml.parse(
                "<!DOCTYPE CreditTransfer [<!ENTITY xxe SYSTEM 'file:///etc/passwd'>]>"
                +XML.replace("Demo Payee","&xxe;")));
        assertThrows(InvalidMoneyAmountException.class,()->PaymentXml.parse(XML.replace("EUR","USD")));
        assertThrows(InvalidMoneyAmountException.class,()->PaymentXml.parse(XML.replace("12.50","12.505")));
        assertThrows(InvalidMoneyAmountException.class,()->PaymentXml.parse(XML.replace(
                "<CreditorName>Demo Payee</CreditorName>","<CreditorName>A</CreditorName><CreditorName>B</CreditorName>")));
    }
}
