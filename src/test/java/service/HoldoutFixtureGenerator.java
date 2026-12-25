package service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

/** Explicitly invoked once to create the frozen synthetic holdout. */
class HoldoutFixtureGenerator {
    record Fixture(String id,String institution,String person,boolean bank,boolean scan,boolean multi,
                   boolean alternate,boolean ambiguous) {}
    static final List<Fixture> SET=List.of(
        new Fixture("hold_bank_a","Juniper Valley Bank","Morgan Hale",true,false,true,false,false),
        new Fixture("hold_bank_b","Cedar Harbor Credit Union","Ellis Rowan",true,true,false,true,false),
        new Fixture("hold_bank_c","Mesa Orchard Bank","Taylor Finch",true,false,false,true,true),
        new Fixture("hold_pay_a","Northwind Ceramics","Jamie Bell",false,false,false,false,false),
        new Fixture("hold_pay_b","Copperfield Transit","Robin Lake",false,true,false,true,false),
        new Fixture("hold_pay_c","Willow Instruments","Casey Reed",false,false,true,true,true));
    static void line(PDPageContentStream c,float x,float y,String s) throws Exception {
        c.beginText(); c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),11);
        c.newLineAtOffset(x,y); c.showText(s); c.endText();
    }
    static void page(PDDocument d,Fixture f,int page) throws Exception {
        PDPage p=new PDPage(); d.addPage(p);
        try(var c=new PDPageContentStream(d,p)) {
            if(page==1) {
                line(c,45,750,f.bank?"Bank statement":"Earnings statement");
                line(c,45,728,(f.bank?"Institution: ":"Employer name: ")+f.institution);
                line(c,45,706,(f.bank?"Account holder: ":"Employee name: ")+f.person);
                if(f.ambiguous) line(c,45,685,(f.bank?"Account holder: ":"Employee name: ")+"Jordan Vale");
                line(c,45,660,"Start date: 2025-04-01");
                line(c,45,638,"End date: 2025-04-30");
                if(f.bank) {
                    line(c,45,616,"Beginning balance: $1000.00");
                    line(c,45,594,"Ending balance: $940.00");
                } else {
                    line(c,45,616,"Pay date: 2025-05-02");
                    line(c,45,594,"Gross pay: $1200.00");
                    line(c,45,572,"Net pay: $1000.00");
                }
                line(c,45,550,"Currency: USD");
            }
            float y=page==1?510:740;
            if(f.bank) {
                if(f.alternate) { line(c,45,y,"Description"); line(c,300,y,"Date"); line(c,410,y,"Debit"); }
                else { line(c,45,y,"Date"); line(c,155,y,"Description"); line(c,430,y,"Debit"); }
                for(int i=0;i<2;i++) {
                    y-=23; String date=page==1?(i==0?"04/03/2025":"04/04/2025"):(i==0?"04/12/2025":"04/13/2025");
                    String desc="Transit Fare";
                    if(f.alternate) { line(c,45,y,desc); line(c,300,y,date); line(c,410,y,i==0?"10.00":"20.00"); }
                    else { line(c,45,y,date); line(c,155,y,desc); line(c,430,y,i==0?"10.00":"20.00"); }
                }
            } else {
                line(c,45,y,"Earnings"); line(c,300,y,"Current"); line(c,420,y,"YTD");
                line(c,45,y-23,"Regular"); line(c,300,y-23,"1200.00"); line(c,420,y-23,"2400.00");
                if(!f.multi || page==2) {
                    line(c,45,y-60,"Deductions"); line(c,300,y-60,"Current"); line(c,420,y-60,"YTD");
                    line(c,45,y-83,"Tax"); line(c,300,y-83,"200.00"); line(c,420,y-83,"400.00");
                }
            }
            line(c,45,35,"Page "+page);
        }
    }
    @Test void generate() throws Exception {
        Path root=Path.of("holdout/phase-1.6"); Files.createDirectories(root.resolve("pdf"));
        if(Files.exists(root.resolve("labels.json"))) throw new IllegalStateException("Frozen holdout already exists");
        var labels=new ArrayList<Map<String,Object>>();
        for(Fixture f:SET) {
            try(var d=new PDDocument()) {
                page(d,f,1); if(f.multi) page(d,f,2);
                Path out=root.resolve("pdf").resolve(f.id+".pdf");
                if(!f.scan) d.save(out.toFile());
                else try(var scanned=new PDDocument()) {
                    var renderer=new PDFRenderer(d);
                    for(int i=0;i<d.getNumberOfPages();i++) {
                        BufferedImage img=renderer.renderImageWithDPI(i,150);
                        var p=new PDPage(d.getPage(i).getMediaBox()); scanned.addPage(p);
                        var image=LosslessFactory.createFromImage(scanned,img);
                        try(var c=new PDPageContentStream(scanned,p)) {
                            c.drawImage(image,0,0,p.getMediaBox().getWidth(),p.getMediaBox().getHeight());
                        }
                    }
                    scanned.save(out.toFile());
                }
            }
            var scalars=new LinkedHashMap<String,Object>();
            scalars.put(f.bank?"institutionName":"employerName",f.institution);
            if(!f.ambiguous) scalars.put(f.bank?"accountHolderName":"employeeName",f.person);
            scalars.put("startDate","2025-04-01"); scalars.put("endDate","2025-04-30");
            if(f.bank) { scalars.put("beginningBalance",1000); scalars.put("endingBalance",940); }
            else { scalars.put("payDate","2025-05-02"); scalars.put("grossEarnings",1200); scalars.put("netPay",1000); }
            var rows=new ArrayList<Map<String,Object>>();
            if(f.bank) for(int p=1;p<=(f.multi?2:1);p++) for(int i=0;i<2;i++)
                rows.add(Map.of("transactionDate",p==1?(i==0?"2025-04-03":"2025-04-04"):(i==0?"2025-04-12":"2025-04-13"),
                    "description","Transit Fare","amount",i==0?10:20,"direction","DEBIT"));
            labels.add(Map.of("id",f.id,"type",f.bank?"BANK_STATEMENT":"PAYSTUB","scanned",f.scan,
                "ambiguous",f.ambiguous,"scalars",scalars,"transactions",rows,
                "otherEarnings",f.bank?List.of():List.of(Map.of("description","Regular","amount",1200,"yearToDateAmount",2400)),
                "deductions",f.bank?List.of():List.of(Map.of("description","Tax","amount",200,"yearToDateAmount",400))));
        }
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(root.resolve("labels.json").toFile(),labels);
    }
}
