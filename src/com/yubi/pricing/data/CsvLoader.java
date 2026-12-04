package com.yubi.pricing.data;

import com.yubi.pricing.calendar.BusinessDayConvention;
import com.yubi.pricing.daycount.DayCount;
import com.yubi.pricing.model.Bond;
import com.yubi.pricing.model.PricingRequest;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads pricing requests from CSV:
 * id,face,coupon_rate,frequency,issue_date,maturity_date,day_count,business_day,settlement_date,yield,clean_price
 * (exactly one of yield / clean_price per row; '#' lines and the header are skipped).
 */
public final class CsvLoader {
    private CsvLoader() {}

    public static List<PricingRequest> load(Path file) throws IOException {
        List<PricingRequest> out = new ArrayList<>();
        int lineNo = 0;
        for (String line : Files.readAllLines(file)) {
            lineNo++;
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#") || t.startsWith("id,")) continue;
            String[] c = t.split(",", -1);
            if (c.length < 11) throw new IllegalArgumentException(file + ":" + lineNo + " expected 11 columns");
            Bond b = new Bond(c[0].trim(), new BigDecimal(c[1].trim()), new BigDecimal(c[2].trim()),
                    Integer.parseInt(c[3].trim()), LocalDate.parse(c[4].trim()), LocalDate.parse(c[5].trim()),
                    DayCount.parse(c[6]), BusinessDayConvention.parse(c[7]), BigDecimal.valueOf(100));
            BigDecimal y = c[9].isBlank() ? null : new BigDecimal(c[9].trim());
            BigDecimal p = c[10].isBlank() ? null : new BigDecimal(c[10].trim());
            out.add(new PricingRequest(b, LocalDate.parse(c[8].trim()), y, p));
        }
        return out;
    }
}
