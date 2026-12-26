import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.*;
import javax.imageio.stream.ImageOutputStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.ImageType;

/** Image transformations for synthetic evaluation fixtures only. */
class Phase122ImageTransform {
    public static void main(String[] args) throws Exception {
        BufferedImage in;
        try(var doc=Loader.loadPDF(new File(args[0]))) {
            in=new PDFRenderer(doc).renderImageWithDPI(0,Float.parseFloat(args[3]),ImageType.RGB);
        }
        String mode=args[2];
        int w=in.getWidth(),h=in.getHeight();
        boolean quarter=mode.equals("rotate90");
        BufferedImage out=new BufferedImage(quarter?h:w,quarter?w:h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=out.createGraphics();
        g.setColor(Color.WHITE);g.fillRect(0,0,out.getWidth(),out.getHeight());
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        AffineTransform tx=new AffineTransform();
        if(quarter) {tx.translate(h,0);tx.rotate(Math.PI/2);}
        if(mode.equals("skew4")) {tx.translate(0,h/2.0);tx.shear(0,Math.tan(Math.toRadians(4)));tx.translate(0,-h/2.0);}
        g.drawImage(in,tx,null);g.dispose();
        if(mode.equals("lowcontrast")) {
            for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
                int rgb=out.getRGB(x,y),r=(rgb>>16)&255,gr=(rgb>>8)&255,b=rgb&255;
                out.setRGB(x,y,new Color(180+r*75/255,180+gr*75/255,180+b*75/255).getRGB());
            }
        }
        ImageWriter writer=ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p=writer.getDefaultWriteParam();p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(mode.equals("jpeg20")?0.2f:0.95f);
        try(ImageOutputStream stream=ImageIO.createImageOutputStream(new File(args[1]))) {
            writer.setOutput(stream);writer.write(null,new IIOImage(out,null,null),p);
        } finally { writer.dispose(); }
        System.out.println(out.getWidth()+" "+out.getHeight());
    }
}
